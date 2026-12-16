"""Bangla accuracy eval (P10): CER, WER and RTF per sherpa-onnx model on the FLEURS bn_in test split (CC-BY-4.0).

Run through scripts/eval-bangla.ps1 (venv with sherpa-onnx 2.0.4 and jiwer, `python -I`). Audio and model files go to --work, never into the repo.
Model files come from SherpaPacks.kt (same revision and SHA-256 the app pins) plus scripts/bangla-candidates.json; every file is hash-checked.
Results are cached per model in <work>/results/<id>.json, so a rerun only does what is missing.
"""
import argparse, hashlib, io, json, re, sys, tarfile, time, unicodedata, urllib.request, wave
from pathlib import Path

import numpy as np
import jiwer
import sherpa_onnx as so

REPO = Path(__file__).resolve().parent.parent
FLEURS = "https://huggingface.co/datasets/google/fleurs/resolve/main/data/bn_in"
# id -> (family, language for whisper). Whisper ids are the app's ids; language "bn" is what the app passes.
FAMILY = {
    "indic-bn": "nemo_ctc", "omnilingual-300m": "omnilingual", "omnilingual-1b": "omnilingual", "dolphin-small": "dolphin",
    "bangla-vosk": "zipformer_online", "fastconformer-bn": "nemo_ctc", "meetsync-indic": "nemo_ctc",   # the last is a candidate, not in the app
    "whisper-tiny": "whisper", "whisper-small": "whisper", "whisper-medium": "whisper", "whisper-turbo": "whisper", "whisper-large-v3": "whisper",
}
ORDER = ["bangla-vosk", "indic-bn", "dolphin-small", "omnilingual-300m", "omnilingual-1b", "fastconformer-bn",
         "whisper-tiny", "whisper-small", "whisper-medium", "whisper-turbo", "whisper-large-v3"]
_DIGITS = {ord(c): str(i) for i, c in enumerate("০১২৩৪৫৬৭৮৯")}


def norm(text: str) -> str:
    """NFC, Bangla digits to ASCII, no punctuation or symbols, no zero-width marks, single spaces."""
    t = unicodedata.normalize("NFC", text).translate(_DIGITS)
    t = "".join(c for c in t if unicodedata.category(c)[0] not in "PS" and c not in "‌‍​﻿")
    return " ".join(t.split())


def fetch(url: str, dest: Path, sha: str | None):
    if dest.exists() and (sha is None or hashlib.sha256(dest.read_bytes()).hexdigest() == sha):
        return
    dest.parent.mkdir(parents=True, exist_ok=True)
    print("  download", dest.name, flush=True)
    tmp = dest.with_suffix(dest.suffix + ".part")
    with urllib.request.urlopen(url) as r, open(tmp, "wb") as f:
        while chunk := r.read(1 << 20):
            f.write(chunk)
    if sha and hashlib.sha256(tmp.read_bytes()).hexdigest() != sha:
        tmp.unlink()
        raise SystemExit(f"SHA-256 mismatch for {url}")
    tmp.replace(dest)


def packs() -> dict:
    """id -> {repo, rev, files{name: sha}} from SherpaPacks.kt and the candidates file."""
    out = {}
    src = (REPO / "core/speech/src/main/kotlin/app/talkto/speech/SherpaPacks.kt").read_text(encoding="utf-8")
    for m in re.finditer(r'sherpa\("([^"]+)",\s*"([^"]+)",\s*"([0-9a-f]{40})",(.*?)\)(?:,\n|\n\s*\))', src, re.S):
        files = dict(re.findall(r'"([^"]+)" to "([0-9a-f]{64})"', m.group(4)))
        out[m.group(1)] = {"repo": m.group(2), "rev": m.group(3), "files": files}
    cand = REPO / "scripts/bangla-candidates.json"
    if cand.exists():
        out.update(json.loads(cand.read_text(encoding="utf-8")))
    return out


def prepare(work: Path, n: int):
    clips = work / "clips"
    index = work / "refs.json"
    if index.exists():
        refs = json.loads(index.read_text(encoding="utf-8"))
        if len(refs) >= n:
            return dict(list(refs.items())[:n])
    clips.mkdir(parents=True, exist_ok=True)
    tsv = work / "test.tsv"
    fetch(f"{FLEURS}/test.tsv", tsv, None)
    text = {}
    for line in tsv.read_text(encoding="utf-8").splitlines():
        c = line.split("\t")
        if len(c) > 3:
            text[c[1]] = c[2]
    refs = {}
    print("streaming FLEURS bn_in test audio", flush=True)
    with urllib.request.urlopen(f"{FLEURS}/audio/test.tar.gz") as r, tarfile.open(fileobj=r, mode="r|gz") as tar:
        for member in tar:
            name = Path(member.name).name
            if not member.isfile() or name not in text:
                continue
            ref = norm(text[name])
            if not ref:
                continue
            (clips / name).write_bytes(tar.extractfile(member).read())
            refs[name] = ref
            if len(refs) >= n:
                break
    index.write_text(json.dumps(refs, ensure_ascii=False), encoding="utf-8")
    return refs


def load_wav(path: Path) -> np.ndarray:
    """16 kHz mono PCM16 or float32 WAV (FLEURS ships float32, which the wave module refuses)."""
    b = path.read_bytes()
    assert b[:4] == b"RIFF" and b[8:12] == b"WAVE", path
    pos, fmt = 12, None
    while pos + 8 <= len(b):
        cid, size = b[pos:pos + 4], int.from_bytes(b[pos + 4:pos + 8], "little")
        body = b[pos + 8:pos + 8 + size]
        if cid == b"fmt ":
            fmt = (int.from_bytes(body[0:2], "little"), int.from_bytes(body[2:4], "little"), int.from_bytes(body[4:8], "little"), int.from_bytes(body[14:16], "little"))
        elif cid == b"data":
            tag, ch, rate, bits = fmt
            assert ch == 1 and rate == 16000, (path, fmt)
            if tag == 3 and bits == 32:
                return np.frombuffer(body, dtype="<f4").astype(np.float32)
            if tag == 1 and bits == 16:
                return np.frombuffer(body, dtype="<i2").astype(np.float32) / 32768.0
            raise AssertionError((path, fmt))
        pos += 8 + size + (size & 1)
    raise AssertionError(path)


def recognizer(mid: str, d: Path, threads: int):
    f = FAMILY[mid]
    if f == "whisper":
        pre = next(d.glob("*-encoder.int8.onnx")).name.removesuffix("-encoder.int8.onnx")
        # Same as the app: language bn, tailPaddings -1 (the default here) so Whisper returns words for Bengali.
        return so.OfflineRecognizer.from_whisper(str(d / f"{pre}-encoder.int8.onnx"), str(d / f"{pre}-decoder.int8.onnx"),
                                                 str(d / f"{pre}-tokens.txt"), language="bn", num_threads=threads, tail_paddings=-1)
    if f == "nemo_ctc":
        model = d / "bn/model.int8.onnx" if (d / "bn/model.int8.onnx").exists() else d / "model.int8.onnx"
        return so.OfflineRecognizer.from_nemo_ctc(str(model), str(d / "tokens.txt"), num_threads=threads)
    if f == "dolphin":
        return so.OfflineRecognizer.from_dolphin_ctc(str(d / "model.int8.onnx"), str(d / "tokens.txt"), num_threads=threads)
    if f == "omnilingual":
        return so.OfflineRecognizer.from_omnilingual_asr_ctc(str(d / "model.int8.onnx"), str(d / "tokens.txt"), num_threads=threads)
    if f == "zipformer_online":
        return so.OnlineRecognizer.from_transducer(tokens=str(d / "tokens.txt"), encoder=str(d / "encoder.onnx"), decoder=str(d / "decoder.onnx"),
                                                   joiner=str(d / "joiner.onnx"), num_threads=threads, model_type="zipformer2")
    raise SystemExit(f"no family for {mid}")


def decode(rec, mid: str, pcm: np.ndarray, options: dict) -> str:
    s = rec.create_stream()
    for k, v in options.items():
        s.set_option(k, v)
    s.accept_waveform(16000, pcm)
    if FAMILY[mid] == "zipformer_online":
        s.accept_waveform(16000, np.zeros(8000, dtype=np.float32))  # same half second of silence as the app
        s.input_finished()
        while rec.is_ready(s):
            rec.decode_stream(s)
        r = rec.get_result(s)
        return (r if isinstance(r, str) else r.text).strip()
    rec.decode_stream(s)
    return s.result.text.strip()


def run_model(mid: str, info: dict, refs: dict, work: Path, threads: int, options: dict, tag: str):
    label = f"{mid}@{tag}" if tag else mid
    out = work / "results" / f"{label}.json"
    if out.exists():
        return json.loads(out.read_text(encoding="utf-8"))
    d = work / "models" / mid
    print(f"== {mid}", flush=True)
    for name, sha in info["files"].items():
        fetch(f"https://huggingface.co/{info['repo']}/resolve/{info['rev']}/{name}", d / name, sha)
    rec = recognizer(mid, d, threads)
    audio_s = 0.0
    decode_s = 0.0
    hyps = {}
    for i, name in enumerate(refs):
        pcm = load_wav(work / "clips" / name)
        t = time.perf_counter()
        hyps[name] = decode(rec, mid, pcm, options)
        decode_s += time.perf_counter() - t
        audio_s += len(pcm) / 16000
        if i % 25 == 24:
            print(f"  {i + 1}/{len(refs)}", flush=True)
    del rec
    r = [refs[n] for n in refs]
    h = [norm(hyps[n]) for n in refs]
    # An empty hypothesis counts as all deleted; jiwer needs a non-empty string only for the reference.
    res = {"id": label, "clips": len(r), "audioSeconds": round(audio_s, 1), "decodeSeconds": round(decode_s, 1),
           "cer": jiwer.cer(r, h), "wer": jiwer.wer(r, h), "rtf": decode_s / audio_s,
           "empty": sum(1 for x in h if not x), "hyps": {n: hyps[n] for n in refs}}
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(res, ensure_ascii=False), encoding="utf-8")
    print(f"  CER {res['cer']*100:.2f}%  WER {res['wer']*100:.2f}%  RTF {res['rtf']:.3f}  empty {res['empty']}", flush=True)
    return res


def table(work: Path) -> str:
    """The markdown table of every cached result, lowest CER first."""
    rows = sorted((json.loads(f.read_text(encoding="utf-8")) for f in (work / "results").glob("*.json")), key=lambda r: r["cer"])
    out = ["| # | Model | Clips | CER % | WER % | RTF | x real time | Empty |", "|---|---|---:|---:|---:|---:|---:|---:|"]
    for i, r in enumerate(rows, 1):
        out.append(f"| {i} | `{r['id']}` | {r['clips']} | {r['cer'] * 100:.2f} | {r['wer'] * 100:.2f} | {r['rtf']:.3f} | {1 / r['rtf']:.1f} | {r['empty']} |")
    return "\n".join(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--table", action="store_true", help="print the markdown table of the cached results and stop")
    ap.add_argument("--work", required=True, type=Path)
    ap.add_argument("--clips", type=int, default=150)
    ap.add_argument("--models", default=",".join(ORDER))
    ap.add_argument("--threads", type=int, default=4)
    ap.add_argument("--stream-option", action="append", default=[], metavar="KEY=VALUE", help="a per-stream option (Whisper: max_tokens_per_second); needs --tag")
    ap.add_argument("--tag", default="", help="suffix of the result name when options differ from the app's")
    a = ap.parse_args()
    if a.table:
        print(table(a.work))
        return
    a.work.mkdir(parents=True, exist_ok=True)
    refs = prepare(a.work, a.clips)
    print(f"{len(refs)} clips", flush=True)
    p = packs()
    for mid in a.models.split(","):
        if mid not in p:
            sys.exit(f"{mid}: not in SherpaPacks.kt or the candidates file")
        run_model(mid, p[mid], refs, a.work, a.threads, dict(o.split("=", 1) for o in a.stream_option), a.tag)


if __name__ == "__main__":
    main()

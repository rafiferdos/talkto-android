"""Accuracy eval: CER, WER, deletions and RTF per sherpa-onnx model on the FLEURS bn_in (default) or en_us (--lang en) test split (CC-BY-4.0).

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
FLEURS = "https://huggingface.co/datasets/google/fleurs/resolve/main/data/"
# bn and en are the measured evals; the others only smoke a model on a clip of its own language
DIRS = {"bn": "bn_in", "en": "en_us", "es": "es_419", "zh": "cmn_hans_cn", "yue": "yue_hant_hk", "ja": "ja_jp", "ko": "ko_kr", "ar": "ar_eg", "uk": "uk_ua", "vi": "vi_vn", "ru": "ru_ru"}
def app_families() -> dict:
    """id -> SherpaFamily, read from the app's own map, so a model is wired here the way the app wires it."""
    src = (REPO / "core/speech/src/main/kotlin/app/talkto/speech/SherpaSpeechEngine.kt").read_text(encoding="utf-8")
    out = dict(re.findall(r'"([^"]+)" to SherpaFamily\.(\w+)', src))
    out["meetsync-indic"] = "NemoCtc"   # a candidate, not in the app
    return out


FAMILY = app_families()
ORDER = ["bangla-vosk", "indic-bn", "dolphin-small", "omnilingual-300m", "omnilingual-1b", "fastconformer-bn",
         "whisper-tiny", "whisper-small", "whisper-medium", "whisper-turbo", "whisper-large-v3"]
_DIGITS = {ord(c): str(i) for i, c in enumerate("০১২৩৪৫৬৭৮৯")}


def norm(text: str) -> str:
    """NFC, Bangla digits to ASCII, no punctuation or symbols, no zero-width marks, single spaces."""
    t = unicodedata.normalize("NFC", text).translate(_DIGITS)
    t = "".join(c for c in t if unicodedata.category(c)[0] not in "PS" and c not in "‌‍​﻿")
    return " ".join(t.lower().split())


def fetch(url: str, dest: Path, sha: str | None):
    if dest.exists() and (sha is None or hashlib.sha256(dest.read_bytes()).hexdigest() == sha):
        return
    dest.parent.mkdir(parents=True, exist_ok=True)
    print("  download", dest.name, flush=True)
    tmp = dest.with_suffix(dest.suffix + ".part")
    with urllib.request.urlopen(url, timeout=120) as r, open(tmp, "wb") as f:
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


def prepare(work: Path, n: int, lang: str):
    base = FLEURS + DIRS[lang]
    suffix = "" if lang == "bn" else f"-{lang}"
    clips = work / f"clips{suffix}"
    index = work / f"refs{suffix}.json"
    if index.exists():
        refs = json.loads(index.read_text(encoding="utf-8"))
        if len(refs) >= n:
            return dict(list(refs.items())[:n])
    clips.mkdir(parents=True, exist_ok=True)
    tsv = work / f"test{suffix}.tsv"
    fetch(f"{base}/test.tsv", tsv, None)
    text = {}
    for line in tsv.read_text(encoding="utf-8").splitlines():
        c = line.split("\t")
        if len(c) > 3:
            text[c[1]] = c[2]
    refs = {}
    print(f"streaming FLEURS {DIRS[lang]} test audio", flush=True)
    with urllib.request.urlopen(f"{base}/audio/test.tar.gz") as r, tarfile.open(fileobj=r, mode="r|gz") as tar:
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


def one(d: Path, part: str, prefix: bool = False) -> str:
    """The single file of the model that plays this part (the rule of SherpaFiles.kt)."""
    hit = [f for f in d.rglob("*") if f.is_file() and f.suffix in (".onnx", ".ort") and (f.name.startswith(part) if prefix else part in f.name)]
    assert len(hit) == 1, (part, hit)
    return str(hit[0])


def recognizer(mid: str, d: Path, threads: int, lang: str):
    f = FAMILY[mid]
    R, O = so.OfflineRecognizer, so.OnlineRecognizer
    tok = str(next(d.glob("*tokens.txt"), d / "none"))
    kw = dict(num_threads=threads)
    if f == "Whisper":
        # Same as the app: tailPaddings -1 for Bangla so Whisper returns words, 1000 for English.
        return R.from_whisper(one(d, "encoder"), one(d, "decoder"), tok, language=lang, tail_paddings=-1 if lang == "bn" else 1000, **kw)
    if f in ("NemoTransducer", "Transducer"):
        return R.from_transducer(one(d, "encoder"), one(d, "decoder"), one(d, "joiner"), tok, model_type="nemo_transducer" if f == "NemoTransducer" else "", **kw)
    if f in ("StreamingZipformer", "StreamingNemoTransducer"):
        return O.from_transducer(tokens=tok, encoder=one(d, "encoder"), decoder=one(d, "decoder"), joiner=one(d, "joiner"), **kw)
    if f == "StreamingNemoCtc":
        return O.from_nemo_ctc(tokens=tok, model=one(d, "model"), **kw)
    if f == "MoonshineV1":
        return R.from_moonshine(one(d, "preprocess", True), one(d, "encode.", True), one(d, "uncached_decode", True), one(d, "cached_decode", True), tok, **kw)
    if f == "MoonshineV2":
        return R.from_moonshine_v2(one(d, "encoder"), one(d, "decoder_model_merged"), tok, **kw)
    if f == "Canary":
        return R.from_nemo_canary(one(d, "encoder"), one(d, "decoder"), tok, src_lang="en", tgt_lang="en", **kw)
    if f == "Cohere":
        return R.from_cohere_transcribe(encoder=one(d, "encoder"), decoder=one(d, "decoder"), tokens=tok, language=lang, **kw)
    if f == "FunAsrNano":
        return R.from_funasr_nano(one(d, "encoder_adaptor"), one(d, "llm"), one(d, "embedding"), str(next(d.rglob("vocab.json")).parent), **kw)
    if f == "Qwen3":
        return R.from_qwen3_asr(one(d, "conv_frontend"), one(d, "encoder"), one(d, "decoder"), str(next(d.rglob("vocab.json")).parent), **kw)
    single = {"SenseVoice": R.from_sense_voice, "Dolphin": R.from_dolphin_ctc, "Omnilingual": R.from_omnilingual_asr_ctc, "NemoCtc": R.from_nemo_ctc,
              "Paraformer": R.from_paraformer, "ZipformerCtc": R.from_zipformer_ctc, "WenetCtc": R.from_wenet_ctc, "MedAsr": R.from_medasr_ctc, "FireRedCtc": R.from_fire_red_asr_ctc}[f]
    extra = dict(use_itn=True, language=lang) if f == "SenseVoice" else {}
    return single(one(d, "model"), tok, **extra, **kw)


def decode(rec, mid: str, pcm: np.ndarray, options: dict) -> str:
    s = rec.create_stream()
    for k, v in options.items():
        s.set_option(k, v)
    s.accept_waveform(16000, pcm)
    if FAMILY[mid].startswith("Streaming"):
        s.accept_waveform(16000, np.zeros(8000, dtype=np.float32))  # same half second of silence as the app
        s.input_finished()
        while rec.is_ready(s):
            rec.decode_stream(s)
        r = rec.get_result(s)
        return (r if isinstance(r, str) else r.text).strip()
    rec.decode_stream(s)
    return s.result.text.strip()


def run_model(mid: str, info: dict, refs: dict, work: Path, threads: int, options: dict, tag: str, lang: str, chunks: dict):
    label = f"{mid}@{tag}" if tag else mid
    out = work / ("results" if lang == "bn" else f"results-{lang}") / f"{label}.json"
    if out.exists():
        return json.loads(out.read_text(encoding="utf-8"))
    d = work / "models" / mid
    print(f"== {mid}", flush=True)
    for name, sha in info["files"].items():
        fetch(f"https://huggingface.co/{info['repo']}/resolve/{info['rev']}/{name}", d / name, sha)
    rec = recognizer(mid, d, threads, lang)
    audio_s = 0.0
    decode_s = 0.0
    hyps = {}
    for i, name in enumerate(refs):
        pcm = load_wav(work / ("clips" if lang == "bn" else f"clips-{lang}") / name)
        t = time.perf_counter()
        # whole clip, or piece by piece at the app Segmenter's cut points
        parts = [np.clip(pcm[a:b] * g, -1, 1) for a, b, g in chunks[name]] if chunks else [pcm]
        hyps[name] = " ".join(decode(rec, mid, x, options) for x in parts)
        decode_s += time.perf_counter() - t
        audio_s += len(pcm) / 16000
        if i % 25 == 24:
            print(f"  {i + 1}/{len(refs)}", flush=True)
    del rec
    r = [refs[n] for n in refs]
    h = [norm(hyps[n]) for n in refs]
    # An empty hypothesis counts as all deleted; jiwer needs a non-empty string only for the reference.
    w = jiwer.process_words(r, h)
    words = sum(len(x.split()) for x in r)
    res = {"id": label, "deletions": w.deletions / words, "words": words, "clips": len(r), "audioSeconds": round(audio_s, 1), "decodeSeconds": round(decode_s, 1),
           "cer": jiwer.cer(r, h), "wer": jiwer.wer(r, h), "rtf": decode_s / audio_s,
           "empty": sum(1 for x in h if not x), "hyps": {n: hyps[n] for n in refs}}
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(res, ensure_ascii=False), encoding="utf-8")
    print(f"  DEL {res['deletions']*100:.2f}%  CER {res['cer']*100:.2f}%  WER {res['wer']*100:.2f}%  RTF {res['rtf']:.3f}  empty {res['empty']}", flush=True)
    return res


def table(work: Path, lang: str = "bn") -> str:
    """The markdown table of every cached result, lowest CER first."""
    rows = sorted((json.loads(f.read_text(encoding="utf-8")) for f in (work / ("results" if lang == "bn" else f"results-{lang}")).glob("*.json")), key=lambda r: r["cer" if lang == "bn" else "wer"])
    out = ["| # | Model | Clips | CER % | WER % | Deleted words % | RTF | x real time | Empty |", "|---|---|---:|---:|---:|---:|---:|---:|---:|"]
    for i, r in enumerate(rows, 1):
        out.append(f"| {i} | `{r['id']}` | {r['clips']} | {r['cer'] * 100:.2f} | {r['wer'] * 100:.2f} | {r.get('deletions', float('nan')) * 100:.2f} | {r['rtf']:.3f} | {1 / r['rtf']:.1f} | {r['empty']} |")
    return "\n".join(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--table", action="store_true", help="print the markdown table of the cached results and stop")
    ap.add_argument("--work", required=True, type=Path)
    ap.add_argument("--clips", type=int, default=150)
    ap.add_argument("--lang", choices=list(DIRS), default="bn")
    ap.add_argument("--chunks", type=Path, help="JSON from EvalCutsTest: clip name -> [[from, to, gain]] in samples; decode as the app would hear it")
    ap.add_argument("--models", default=",".join(ORDER))
    ap.add_argument("--threads", type=int, default=4)
    ap.add_argument("--stream-option", action="append", default=[], metavar="KEY=VALUE", help="a per-stream option (Whisper: max_tokens_per_second); needs --tag")
    ap.add_argument("--tag", default="", help="suffix of the result name when options differ from the app's")
    a = ap.parse_args()
    if a.table:
        print(table(a.work, a.lang))
        return
    a.work.mkdir(parents=True, exist_ok=True)
    refs = prepare(a.work, a.clips, a.lang)
    chunks = json.loads(a.chunks.read_text(encoding="utf-8")) if a.chunks else {}
    print(f"{len(refs)} clips", flush=True)
    p = packs()
    for mid in a.models.split(","):
        if mid not in p:
            sys.exit(f"{mid}: not in SherpaPacks.kt or the candidates file")
        try:
            run_model(mid, p[mid], refs, a.work, a.threads, dict(o.split("=", 1) for o in a.stream_option), a.tag, a.lang, chunks)
        except Exception as e:   # one broken model does not stop the smoke run
            print(f"FAILED {mid}: {type(e).__name__}: {e}", flush=True)


if __name__ == "__main__":
    main()

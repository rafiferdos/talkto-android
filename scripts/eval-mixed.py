"""Mixed Bangla and English meetings: can a small model say which language a turn is in, and what does hearing each turn with that language's model cost?
   <venv>/python -I scripts/eval-mixed.py --work <dir> [--clips 24]
FLEURS bn_in and en_us test clips (CC-BY-4.0). A turn counts as English only when the model says "en": for two languages, any other answer (Hindi, Assamese) is Bangla."""
import argparse, importlib.util, json, os, sys, time
from pathlib import Path
import numpy as np, jiwer, sherpa_onnx as so
here = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('ev', here / 'eval-bangla.py'); ev = importlib.util.module_from_spec(spec); spec.loader.exec_module(ev)
a = argparse.ArgumentParser(); a.add_argument('--work', type=Path, required=True); a.add_argument('--clips', type=int, default=24); a = a.parse_args(); sys.stdout.reconfigure(encoding='utf-8')
packs = ev.packs()
def model(i):
    d = a.work / 'models' / i
    for f, sha in packs[i]['files'].items(): ev.fetch(f"https://huggingface.co/{packs[i]['repo']}/resolve/{packs[i]['rev']}/{f}", d / f, sha)
    return d
def load(p):
    b = p.read_bytes(); i = b.index(b'data') + 8; kind = int.from_bytes(b[b.index(b'fmt ') + 8:][:2], 'little')   # FLEURS audio is 32-bit float (3), other files 16-bit
    x = np.frombuffer(b[i:], np.float32) if kind == 3 else np.frombuffer(b[i:len(b) - (len(b) - i) % 2], np.int16).astype(np.float32) / 32768
    top = np.quantile(np.abs(x), 0.998); return np.clip(x * min(20, max(1, 0.9 / max(top, 0.003))), -1, 1)
clips = {}
for lang in ('bn', 'en'):
    refs = ev.prepare(a.work, a.clips, lang); d = a.work / ('clips' if lang == 'bn' else 'clips-en')
    clips[lang] = [(load(d / (n if n.endswith('.wav') else n + '.wav')), t) for n, t in list(refs.items())[:a.clips]]
def spoken(x, s):
    """[s] seconds from the first loud place."""
    e = np.abs(x[:len(x) // 1600 * 1600]).reshape(-1, 1600).mean(1); i = int(np.argmax(e > e.max() * 0.2)) * 1600; return x[i:i + int(s * 16000)]
best = None
for name in ('whisper-tiny', 'whisper-base'):
    d = model(name); f = {k: str(next(d.rglob(f'*{k}*.onnx'))) for k in ('encoder', 'decoder')}
    lid = so.SpokenLanguageIdentification(so.SpokenLanguageIdentificationConfig(whisper=so.SpokenLanguageIdentificationWhisperConfig(encoder=f['encoder'], decoder=f['decoder']), num_threads=4))
    def tell(x):
        s = lid.create_stream(); s.accept_waveform(16000, x); return 'en' if lid.compute(s) == 'en' else 'bn'
    for sec in (1.5, 3, 6, 12):
        t = time.time(); ok = {l: sum(tell(spoken(x, sec)) == l for x, _ in c) for l, c in clips.items()}
        print(f"{name:13} {sec:4} s: Bangla {ok['bn']}/{len(clips['bn'])}, English {ok['en']}/{len(clips['en'])}, {(time.time() - t) / 2 / a.clips * 1000:.0f} ms a turn", flush=True)
    if best is None: best = {l: [tell(x) for x, _ in c] for l, c in clips.items()}
bn, en = model('indic-bn'), model('parakeet-v2'); g = lambda d, k: str(next(d.rglob(f'*{k}*.onnx')))
rec = {'bn': so.OfflineRecognizer.from_nemo_ctc(model=str(next(bn.rglob('*.onnx'))), tokens=str(next(bn.rglob('*tokens*'))), num_threads=4),
       'en': so.OfflineRecognizer.from_transducer(encoder=g(en, 'encoder'), decoder=g(en, 'decoder'), joiner=g(en, 'joiner'), tokens=str(next(en.rglob('*tokens*'))), num_threads=4, model_type='nemo_transducer')}
def hear(l, x): s = rec[l].create_stream(); s.accept_waveform(16000, x); rec[l].decode_stream(s); return ev.norm(s.result.text)
for l, c in clips.items():
    ref = [ev.norm(t) for _, t in c]; known = [hear(l, x) for x, _ in c]; told = [k if w == l else hear(w, x) for (x, _), w, k in zip(c, best[l], known)]
    print(f"{l}: language known: words {jiwer.wer(ref, known):.1%} letters {jiwer.cer(ref, known):.1%} wrong; language told by whisper-tiny: words {jiwer.wer(ref, told):.1%} letters {jiwer.cer(ref, told):.1%} wrong", flush=True)

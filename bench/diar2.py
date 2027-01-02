"""Two-step speaker separation: cautious splitting inside blocks, then joining whole speakers by voice.
Usage: diar2.py DATASET MODEL RATIO BLOCK_MINUTES"""
import glob, io, sys, time
import numpy as np, pyarrow.parquet as pq, sherpa_onnx, soundfile as sf
from huggingface_hub import HfApi, hf_hub_download
from scipy.signal import resample_poly
from diar import der

SR = 16000
def load(name):
    repo, prefix, files, count, start, most = {
        "calls2": ("diarizers-community/simsamu", "data/train", 1, 16, 0, 400),
        "video": ("diarizers-community/voxconverse", "data/dev", 1, 14, 0, 360),
        "meeting": ("diarizers-community/ami", "sdm/test", 2, 6, 300, 480),
        "long": ("diarizers-community/ami", "sdm/test", 2, 4, 0, 2400)}[name]
    paths = sorted(f for f in HfApi().list_repo_files(repo, repo_type="dataset") if f.startswith(prefix))[:files]
    out = []
    for p in paths:
        for batch in pq.ParquetFile(hf_hub_download(repo, p, repo_type="dataset")).iter_batches(batch_size=1):
            r = batch.to_pylist()[0]
            x, sr = sf.read(io.BytesIO(r["audio"]["bytes"]), dtype="float32", always_2d=True)
            x = x[:, 0] if sr == SR else resample_poly(x[:, 0], SR // sr, 1).astype(np.float32)
            x = x[start * SR:(start + most) * SR]
            segs = [(max(0, a - start), min(len(x) / SR, b - start), s) for a, b, s in zip(r["timestamps_start"], r["timestamps_end"], r["speakers"])]
            out.append((x, [s for s in segs if s[1] > s[0]]))
            if len(out) == count: return out
    return out

def cuts(x, most):  # blocks end at the quietest moment of their last 20 seconds
    out, at = [0], 0
    while len(x) - at > most * SR * 1.25:
        w = np.abs(x[at:at + most * SR]); f = SR // 2
        starts = np.arange(len(w) - 20 * SR, len(w) - f + 1, f // 2)
        at += int(min(starts, key=lambda s: w[s:s + f].sum())) + f // 2; out.append(at)
    return list(zip(out, out[1:] + [len(x)]))

def main():
    name, emb, ratio, minutes = sys.argv[1], sys.argv[2], float(sys.argv[3]), float(sys.argv[4])
    data = load(name); seg = glob.glob("models/seg/**/model.onnx", recursive=True)[0]
    total = sum(len(x) for x, _ in data) / SR
    def talk(segs, least=0):
        t = {}
        for a, b, s in segs: t[s] = t.get(s, 0) + b - a
        return [s for s in t if t[s] >= least]
    true = [len(talk(segs)) for _, segs in data]; main_ = [len(talk(segs, 10)) for _, segs in data]
    print(f"{name}: {len(data)} recordings, {total / 60:.0f} min, speakers {true}, with 10 s or more {main_}", flush=True)
    ec = sherpa_onnx.SpeakerEmbeddingExtractorConfig(model=f"models/emb/{emb}.onnx", num_threads=4)
    extractor = sherpa_onnx.SpeakerEmbeddingExtractor(ec)
    def embed(x, segs, most=30):
        parts, n = [], 0
        for a, b in sorted(segs, key=lambda s: s[0] - s[1]):
            p = x[int(a * SR):int(min(b, a + 10) * SR)]; parts.append(p); n += len(p)
            if n >= most * SR: break
        s = extractor.create_stream(); y = np.concatenate(parts); s.accept_waveform(SR, np.pad(y, (0, max(0, SR // 2 - len(y))))); s.input_finished()
        v = np.array(extractor.compute(s)); return v / np.linalg.norm(v)
    def process(x, th, k=-1):
        sd = sherpa_onnx.OfflineSpeakerDiarization(sherpa_onnx.OfflineSpeakerDiarizationConfig(
            segmentation=sherpa_onnx.OfflineSpeakerSegmentationModelConfig(pyannote=sherpa_onnx.OfflineSpeakerSegmentationPyannoteModelConfig(model=seg, window_shift_ratio=ratio), num_threads=4),
            embedding=ec, clustering=sherpa_onnx.FastClusteringConfig(num_clusters=k, threshold=th), min_duration_on=0.2, min_duration_off=0.5))
        return [(s.start, s.end, s.speaker) for s in sd.process(x).sort_by_start_time()]
    def report(label, hyps, t):
        err = ref = 0; found = []
        for (x, segs), h in zip(data, hyps):
            e, r, _, _ = der(segs, h, int(len(x) / SR * 100) + 1); err += e; ref += r; found.append(len({s[2] for s in h}))
        off = sum(abs(a - b) for a, b in zip(found, main_))
        print(f"RESULT {name:8} {emb[:30]:30} shift {ratio:<4} block {minutes:<4} {label:34} DER {100 * err / ref:6.2f}  count off by {off:3} {found} speed {t / total:.3f}", flush=True)
    def join(groups, limit, k, least):  # groups: (segments, seconds, voice)
        big = [i for i, g in enumerate(groups) if g[1] >= least] or list(range(len(groups)))
        if k and len(big) < k: big = sorted(range(len(groups)), key=lambda i: -groups[i][1])[:k]
        cl = [[[i], groups[i][2] * min(groups[i][1], 30)] for i in big]
        def dist(a, b): return 1 - float(a @ b / np.linalg.norm(a) / np.linalg.norm(b))
        while len(cl) > (k or 1):
            d, i, j = min((dist(cl[i][1], cl[j][1]), i, j) for i in range(len(cl)) for j in range(i))
            if not k and d > limit: break
            cl[j] = [cl[j][0] + cl[i][0], cl[j][1] + cl[i][1]]; del cl[i]
        for i in set(range(len(groups))) - set(big):
            min(cl, key=lambda c: dist(c[1], groups[i][2]))[0].append(i)
        return [(a, b, n) for n, c in enumerate(cl) for i in c[0] for a, b in groups[i][0]]
    if name != "long":
        for th, k in ((0.8, None), (0, "known")):
            t = time.time(); report(f"one step {th or k}", [process(x, th or 0.5, m if k else -1) for (x, _), m in zip(data, main_)], time.time() - t)
    for first in (0.5, 0.6, 0.7, 0.8):
        t = time.time(); all_ = []
        for x, _ in data:
            groups = []
            for a, b in cuts(x, int(minutes * 60)):
                local = {}
                for s, e, who in process(x[a:b], first): local.setdefault(who, []).append((s + a / SR, e + a / SR))
                groups += [(g, sum(e - s for s, e in g), embed(x, g)) for g in local.values()]
            all_.append(groups)
        t = time.time() - t
        print("  groups", [len(g) for g in all_])
        for least in (0, 3, 8):
            for limit in (0.3, 0.4, 0.5, 0.6, 0.7):
                report(f"two steps {first} {limit} least {least}", [join(g, limit, None, least) for g in all_], t)
            report(f"two steps {first} known least {least}", [join(g, 0, m, least) for g, m in zip(all_, main_)], t)
if __name__ == "__main__": main()

"""Speaker separation error on public meetings and calls. Usage: diar.py DATASET MODEL RATIO THRESHOLD..."""
import glob, io, sys, time
import numpy as np, pyarrow.parquet as pq, sherpa_onnx, soundfile as sf
from huggingface_hub import HfApi, hf_hub_download
from scipy.optimize import linear_sum_assignment

SR, STEP = 16000, 100  # frames per second for scoring
def load(name):
    repo, prefix, files, count, most = {
        "calls2": ("diarizers-community/simsamu", "data/train", 1, 14, 300),
        "video": ("diarizers-community/voxconverse", "data/dev", 1, 14, 360),
        "meeting": ("diarizers-community/ami", "sdm/test", 2, 6, 480)}[name]
    paths = sorted(f for f in HfApi().list_repo_files(repo, repo_type="dataset") if f.startswith(prefix))[:files]
    out = []
    for p in paths:
        pf = pq.ParquetFile(hf_hub_download(repo, p, repo_type="dataset"))
        for batch in pf.iter_batches(batch_size=1):
            r = batch.to_pylist()[0]
            x, sr = sf.read(io.BytesIO(r["audio"]["bytes"]), dtype="float32", always_2d=True)
            assert sr == SR, sr
            x = x[:, 0]
            start = 300 * SR if name == "meeting" else 0
            x = x[start:start + most * SR]
            segs = [(max(0, a - start / SR), min(len(x) / SR, b - start / SR), s) for a, b, s in zip(r["timestamps_start"], r["timestamps_end"], r["speakers"])]
            out.append((x, [s for s in segs if s[1] > s[0]]))
            if len(out) == count: return out
    return out

def grid(segs, n):
    ids = {s: i for i, s in enumerate(sorted({s[2] for s in segs}))}
    g = np.zeros((max(1, len(ids)), n), bool)
    for a, b, s in segs: g[ids[s], int(a * STEP):int(b * STEP)] = True
    return g
def der(ref, hyp, n, collar=0.25):
    r, h = grid(ref, n), grid(hyp, n)
    keep = np.ones(n, bool)
    for a, b, _ in ref:
        for t in (a, b): keep[max(0, int((t - collar) * STEP)):int((t + collar) * STEP)] = False
    r, h = r[:, keep], h[:, keep]
    m = r.astype(int) @ h.T.astype(int); i, j = linear_sum_assignment(-m)
    nr, nh = r.sum(0), h.sum(0)
    return np.maximum(nr, nh).sum() - m[i, j].sum(), nr.sum(), np.maximum(nr - nh, 0).sum(), np.maximum(nh - nr, 0).sum()

def main():
    name, emb, ratio = sys.argv[1], sys.argv[2], float(sys.argv[3])
    data = load(name); seg = glob.glob("models/seg/**/model.onnx", recursive=True)[0]
    total = sum(len(x) for x, _ in data) / SR
    true = [len({s[2] for s in segs}) for _, segs in data]
    print(f"{name}: {len(data)} recordings, {total / 60:.0f} min, speakers {true}")
    for th in sys.argv[4:]:
        err = ref = miss = fa = 0; found = []; t = time.time()
        for (x, segs), k in zip(data, true):
            sd = sherpa_onnx.OfflineSpeakerDiarization(sherpa_onnx.OfflineSpeakerDiarizationConfig(
                segmentation=sherpa_onnx.OfflineSpeakerSegmentationModelConfig(pyannote=sherpa_onnx.OfflineSpeakerSegmentationPyannoteModelConfig(model=seg, window_shift_ratio=ratio), num_threads=4),
                embedding=sherpa_onnx.SpeakerEmbeddingExtractorConfig(model=f"models/emb/{emb}.onnx", num_threads=4),
                clustering=sherpa_onnx.FastClusteringConfig(num_clusters=k if th == "known" else -1, threshold=0.5 if th == "known" else float(th)),
                min_duration_on=0.2, min_duration_off=0.5))
            hyp = [(s.start, s.end, s.speaker) for s in sd.process(x).sort_by_start_time()]
            found.append(len({h[2] for h in hyp})); e, r, m, f = der(segs, hyp, int(len(x) / SR * STEP) + 1)
            err += e; ref += r; miss += m; fa += f
        print(f"RESULT {name:8} {emb[:44]:44} shift {ratio:<4} limit {th:5} DER {100 * err / ref:6.2f} (miss {100 * miss / ref:5.2f} extra {100 * fa / ref:5.2f})  exact count {sum(a == b for a, b in zip(found, true))}/{len(true)} found {found} speed {(time.time() - t) / total:.3f}", flush=True)
if __name__ == "__main__": main()

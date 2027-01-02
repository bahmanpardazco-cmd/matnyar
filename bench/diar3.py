"""How to join the voices found in blocks, and what to do when the number of people is known.
Usage: diar3.py DATASET BLOCK_MINUTES"""
import glob, sys, time
import numpy as np, sherpa_onnx
from diar import der
from diar2 import SR, cuts, load

name, minutes = sys.argv[1], float(sys.argv[2])
data = load(name); seg = glob.glob("models/seg/**/model.onnx", recursive=True)[0]
def talk(segs, least=0):
    t = {}
    for a, b, s in segs: t[s] = t.get(s, 0) + b - a
    return [s for s in t if t[s] >= least]
true = [len(talk(segs, 10)) for _, segs in data]
total = sum(len(x) for x, _ in data) / SR
print(f"{name}: {len(data)} recordings, {total / 60:.0f} min, speakers with 10 s or more {true}", flush=True)
ec = sherpa_onnx.SpeakerEmbeddingExtractorConfig(model="models/emb/wespeaker_en_voxceleb_CAM++_LM.onnx", num_threads=4)
extractor = sherpa_onnx.SpeakerEmbeddingExtractor(ec)
def embed(x, segs, most=30):
    parts, n = [], 0
    for a, b in sorted(segs, key=lambda s: s[0] - s[1]):
        p = x[int(a * SR):int(min(b, a + 10) * SR)]; parts.append(p); n += len(p)
        if n >= most * SR: break
    s = extractor.create_stream(); y = np.concatenate(parts); s.accept_waveform(SR, np.pad(y, (0, max(0, SR // 2 - len(y))))); s.input_finished()
    v = np.array(extractor.compute(s)); return v / np.linalg.norm(v)
def process(x, th):
    sd = sherpa_onnx.OfflineSpeakerDiarization(sherpa_onnx.OfflineSpeakerDiarizationConfig(
        segmentation=sherpa_onnx.OfflineSpeakerSegmentationModelConfig(pyannote=sherpa_onnx.OfflineSpeakerSegmentationPyannoteModelConfig(model=seg, window_shift_ratio=0.5), num_threads=4),
        embedding=ec, clustering=sherpa_onnx.FastClusteringConfig(num_clusters=-1, threshold=th), min_duration_on=0.2, min_duration_off=0.5))
    return [(s.start, s.end, s.speaker) for s in sd.process(x).sort_by_start_time()]
def dist(a, b): return 1 - float(a @ b / np.linalg.norm(a) / np.linalg.norm(b))
def join(groups, limit, k, least, drop, how):  # groups: (segments, seconds, voice)
    big = [i for i, g in enumerate(groups) if g[1] >= least] or list(range(len(groups)))
    if k and len(big) < k: big = sorted(range(len(groups)), key=lambda i: -groups[i][1])[:k]
    cl = [[[i], groups[i][2] * min(groups[i][1], 30), groups[i][1]] for i in big]
    while len(cl) > (k or 1):
        d, i, j = min((dist(cl[i][1], cl[j][1]), i, j) for i in range(len(cl)) for j in range(i))
        if (not k or how == "top") and d > limit: break
        cl[j] = [cl[j][0] + cl[i][0], cl[j][1] + cl[i][1], cl[j][2] + cl[i][2]]; del cl[i]
    cl.sort(key=lambda c: -c[2])
    spoken = sum(g[1] for g in groups)
    enough = drop if drop >= 1 else drop * spoken
    keep = cl[:k] if k else ([c for c in cl if c[2] >= enough] or cl[:1])
    loose = [i for c in cl if not any(c is o for o in keep) for i in c[0]] + list(set(range(len(groups))) - set(big))
    for i in loose: min(keep, key=lambda c: dist(c[1], groups[i][2]))[0].append(i)
    return [(a, b, n) for n, c in enumerate(keep) for i in c[0] for a, b in groups[i][0]]
def report(label, hyps):
    err = ref = 0; found = []
    for (x, segs), h in zip(data, hyps):
        e, r, _, _ = der(segs, h, int(len(x) / SR * 100) + 1); err += e; ref += r; found.append(len({s[2] for s in h}))
    off = sum(abs(a - b) for a, b in zip(found, true))
    print(f"RESULT {name:8} {'CAM':30} shift {0.5:<4} block {minutes:<4} {label:40} DER {100 * err / ref:6.2f}  count off by {off:3} {found} speed {spent / total:.3f}", flush=True)
for first in (0.7, 0.8, 0.9):
    t = time.time(); all_ = []
    for x, _ in data:
        groups = []
        for a, b in cuts(x, int(minutes * 60)):
            local = {}
            for s, e, who in process(x[a:b], first): local.setdefault(who, []).append((s + a / SR, e + a / SR))
            groups += [(g, sum(e - s for s, e in g), embed(x, g)) for g in local.values()]
        all_.append(groups)
    spent = time.time() - t
    for least in (3, 8):
        for limit in (0.25, 0.3, 0.35, 0.4):
            for drop in (0, 10, 20, 0.01, 0.02, 0.03):
                report(f"{first} {limit} least {least} drop {drop}", [join(g, limit, None, least, drop, "") for g in all_])
            report(f"{first} {limit} least {least} known top", [join(g, limit, m, least, 0, "top") for g, m in zip(all_, true)])
        report(f"{first} least {least} known merge", [join(g, 0, m, least, 0, "merge") for g, m in zip(all_, true)])

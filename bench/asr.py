"""WER of the offline model under recording conditions and cutting strategies. Usage: asr.py DATASET CONFIG..."""
import glob, io, random, re, subprocess, sys, time
import jiwer, numpy as np, pyarrow.parquet as pq, sherpa_onnx, soundfile as sf
from huggingface_hub import snapshot_download

SR = 16000
TABLE = str.maketrans({"ي": "ی", "ى": "ی", "ك": "ک", "ة": "ه", "ۀ": "ه", "أ": "ا", "إ": "ا", "ؤ": "و", "ئ": "ی", "ء": "",
                       **{chr(0x06F0 + i): str(i) for i in range(10)}, **{chr(0x0660 + i): str(i) for i in range(10)}})
def norm(s):
    s = re.sub("[\u064b-\u065f\u0670\u0640]", "", s.translate(TABLE)).replace("\u200c", " ")
    return " ".join(re.sub(r"[^\w\s]", " ", s).split())

def load(name):
    if name == "mixed":
        d = snapshot_download("C1Tech/Persian-ASR-Benchmark", repo_type="dataset")
        rows = [r for f in sorted(glob.glob(d + "/data/*.parquet")) for r in pq.read_table(f).to_pylist()]
        random.Random(1).shuffle(rows)
        items = [(r["audio"]["bytes"], r["transcription"]) for r in rows[:600]]
    else:
        import csv
        d = snapshot_download("shenasa/persian-radio-verified-asr", repo_type="dataset", allow_patterns="test300/*")
        meta = list(csv.DictReader(open(d + "/test300/metadata.csv", encoding="utf-8-sig")))
        print("columns", list(meta[0]))
        key = next(k for k in meta[0] if "file" in k.lower())
        items = [(open(glob.glob(d + "/test300/**/" + m[key].split("/")[-1], recursive=True)[0], "rb").read(), m["gold"]) for m in meta]
    out = []
    for b, t in items:
        x, r = sf.read(io.BytesIO(b), dtype="float32", always_2d=True)
        x = x.mean(1)
        assert r == SR, r
        out.append((x, t))
    return out

def quiet(x, db): return np.round(x * 10 ** (db / 20) * 32768) / 32768
def agc(x, target=0.1, most=10.0, frame=SR // 2):
    n = int(np.ceil(len(x) / frame))
    rms = np.array([np.sqrt(np.mean(x[i * frame:(i + 1) * frame] ** 2)) for i in range(n)]) + 1e-5
    lvl = np.array([rms[max(0, i - 1):i + 2].max() for i in range(n)])
    g = np.clip(target / lvl, 1, most)
    return np.clip(x * np.interp(np.arange(len(x)), (np.arange(n) + .5) * frame, g), -1, 1).astype(np.float32)
def flat(x, target=0.1, most=30.0):  # one gain for the whole piece, from its loud frames
    f = x[:len(x) // 1600 * 1600].reshape(-1, 1600) if len(x) >= 1600 else x[None]
    return np.clip(x * np.clip(target / (np.percentile(np.sqrt((f ** 2).mean(1)), 90) + 1e-5), 1, most), -1, 1)

def aac(x):  # as sent to the online service
    sf.write("t.wav", x, SR); subprocess.run("ffmpeg -v error -y -i t.wav -c:a aac -b:a 48k t.m4a; ffmpeg -v error -y -i t.m4a -ar 16000 t2.wav", shell=True, check=True)
    return sf.read("t2.wav", dtype="float32")[0]

def cuts(x, most, search=5):
    out, at = [0], 0
    while len(x) - at > most * SR:
        w = np.abs(x[at:at + most * SR]); frame = SR // 5
        starts = np.arange(len(w) - search * SR, len(w) - frame + 1, frame // 2)
        best = min(starts, key=lambda s: w[s:s + frame].sum())
        at += int(best) + frame // 2; out.append(at)
    return out + [len(x)]

def main():
    name, configs = sys.argv[1], sys.argv[2:]
    data = load(name)
    print(f"{name}: {len(data)} clips, {sum(len(x) for x, _ in data) / SR / 60:.0f} min; refs with half-space: {sum(chr(0x200c) in t for _, t in data)}")
    rec = {}
    def model(kind):
        if kind not in rec:
            m = glob.glob(f"models/{kind}/**/*.onnx", recursive=True)[0]
            rec[kind] = sherpa_onnx.OfflineRecognizer.from_nemo_ctc(model=m, tokens=glob.glob(f"models/{kind}/**/tokens.txt", recursive=True)[0], num_threads=4)
        return rec[kind]
    def decode(xs, kind="int8"):
        res = []
        for x in xs:
            s = model(kind).create_stream(); s.accept_waveform(SR, np.pad(x, (0, max(0, SR - len(x)))))
            model(kind).decode_stream(s); res.append(s.result)
        return res
    def score(refs, hyps, label, t, secs):
        r, h = [norm(a) for a in refs], [norm(a) for a in hyps]
        keep = [i for i in range(len(r)) if r[i]]
        r, h = [r[i] for i in keep], [h[i] for i in keep]
        c = jiwer.cer([a.replace(" ", "") for a in r], [a.replace(" ", "") or "-" for a in h])
        print(f"RESULT {name:6} {label:34} WER {100 * jiwer.wer(r, h):6.2f}  CER(no spaces) {100 * c:6.2f}  speed {t / secs:.3f}", flush=True)
    for cfg in configs:
        t = time.time()
        if cfg.startswith("clip"):  # every clip on its own
            _, how, kind = cfg.split(":")
            f = {"plain": lambda x: x, "q20": lambda x: quiet(x, -20), "q30": lambda x: quiet(x, -30), "agc": agc, "flat": flat,
                 "q20agc": lambda x: agc(quiet(x, -20)), "q20flat": lambda x: flat(quiet(x, -20)),
                 "q30agc": lambda x: agc(quiet(x, -30), most=30), "q30flat": lambda x: flat(quiet(x, -30)),
                 "agc30": lambda x: agc(x, most=30), "q20agc30": lambda x: agc(quiet(x, -20), most=30), "aac": aac}[how]
            res = decode([f(x) for x, _ in data], kind)
            score([t for _, t in data], [r.text for r in res], cfg, time.time() - t, sum(len(x) for x, _ in data) / SR)
            if how == "plain":
                for i in range(12): print("  REF", data[i][1], "\n  HYP", res[i].text)
        else:  # long:SECONDS:CONTEXT:LEVEL:PROCESS  clips joined into long recordings, every other voice LEVEL dB quieter
            _, most, ctx, level, how = cfg.split(":"); most, ctx = int(most), float(ctx)
            refs, hyps, secs = [], [], 0
            for g in range(0, len(data), 60):
                group = data[g:g + 60]
                x = np.concatenate([quiet(a, float(level) * (i % 2)) for i, (a, _) in enumerate(group)])
                secs += len(x) / SR
                if how == "agc": x = agc(x)
                if how == "flat": x = flat(x)
                if how == "agc30": x = agc(x, most=30)
                c = cuts(x, most); words = []
                spans = [(max(0, int(a - ctx * SR)), min(len(x), int(b + ctx * SR))) for a, b in zip(c, c[1:])]
                for (a, b), (s, e), r in zip(zip(c, c[1:]), spans, decode([x[s:e] for s, e in spans])):
                    cur = []
                    for tok, ts in zip(r.tokens, r.timestamps):
                        at = s + ts * SR
                        if tok.startswith((" ", "▁")) or not cur: cur.append([tok.strip(" ▁"), at])
                        else: cur[-1][0] += tok
                    words += [w for w, at in cur if (a <= at or a == 0) and (at < b or b == len(x))]
                refs.append(" ".join(t for _, t in group)); hyps.append(" ".join(words))
            score(refs, hyps, cfg, time.time() - t, secs)
main()

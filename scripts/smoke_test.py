"""Runs the bundled models on the sample audio published with them."""
import glob
import sys
import wave

import numpy as np
import sherpa_onnx

d = "app/src/main/assets/model"
rec = sherpa_onnx.OfflineRecognizer.from_nemo_ctc(
    model=f"{d}/model.onnx", tokens=f"{d}/tokens.txt", num_threads=2)
wavs = sorted(glob.glob("build/model/**/*.wav", recursive=True))
if not wavs:
    print("::warning::Model loads, but it ships no sample audio: accuracy NOT checked")
for path in wavs:
    with wave.open(path) as w:
        assert w.getsampwidth() == 2, path
        pcm = np.frombuffer(w.readframes(w.getnframes()), np.int16)
        pcm = pcm.reshape(-1, w.getnchannels()).mean(axis=1).astype(np.float32) / 32768
        s = rec.create_stream()
        s.accept_waveform(w.getframerate(), pcm)
    rec.decode_stream(s)
    print(path, "->", s.result.text)
    if not any("\u0600" <= c <= "\u06ff" for c in s.result.text):
        sys.exit(f"No Persian text produced for {path}")

# Speaker separation, on a sample with two known speakers
s = "app/src/main/assets/speakers"
with wave.open("build/speakers/two-speakers.wav") as w:
    assert (w.getframerate(), w.getnchannels(), w.getsampwidth()) == (16000, 1, 2)
    pcm = np.frombuffer(w.readframes(w.getnframes()), np.int16).astype(np.float32) / 32768
for wanted in (2, -1):
    sd = sherpa_onnx.OfflineSpeakerDiarization(sherpa_onnx.OfflineSpeakerDiarizationConfig(
        segmentation=sherpa_onnx.OfflineSpeakerSegmentationModelConfig(
            pyannote=sherpa_onnx.OfflineSpeakerSegmentationPyannoteModelConfig(model=f"{s}/segmentation.onnx")),
        embedding=sherpa_onnx.SpeakerEmbeddingExtractorConfig(model=f"{s}/embedding.onnx"),
        clustering=sherpa_onnx.FastClusteringConfig(num_clusters=wanted, threshold=0.5)))
    turns = sd.process(pcm).sort_by_start_time()
    found = len({t.speaker for t in turns})
    print(f"speakers wanted={wanted} found={found}:", [(round(t.start, 1), round(t.end, 1), t.speaker) for t in turns])
    if wanted == 2 and found != 2:
        sys.exit("Speaker separation did not find both speakers")
    if wanted == -1 and found != 2:
        print(f"::warning::Automatic speaker count found {found} instead of 2")

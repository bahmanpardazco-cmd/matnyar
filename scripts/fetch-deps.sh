#!/usr/bin/env bash
# Downloads the speech library and the models (not kept in git).
set -euo pipefail
cd "$(dirname "$0")/.."
base=https://github.com/k2-fsa/sherpa-onnx/releases/download
model=sherpa-onnx-nemo-ctc-fa-shenava-koochik-v1.0-non-streaming-int8-2026-06-26
mkdir -p app/libs app/src/main/assets/{model,speakers} build/{model,speakers}
curl -fL --retry 3 -o app/libs/sherpa-onnx.aar "$base/v2.0.4/sherpa-onnx-2.0.4.aar" &
aar=$!
curl -fL --retry 3 "$base/asr-models/$model.tar.bz2" | tar xj -C build/model
curl -fL --retry 3 "$base/speaker-segmentation-models/sherpa-onnx-pyannote-segmentation-3-0.tar.bz2" | tar xj -C build/speakers
cp "$(find build/speakers -name model.onnx)" app/src/main/assets/speakers/segmentation.onnx
curl -fL --retry 3 -o app/src/main/assets/speakers/embedding.onnx \
  "$base/speaker-recongition-models/wespeaker_en_voxceleb_resnet34_LM.onnx"
curl -fL --retry 3 -o build/speakers/two-speakers.wav "$base/speaker-segmentation-models/1-two-speakers-en.wav"
wait "$aar"
onnx=$(find build/model -name '*.onnx')
[ "$(echo "$onnx" | grep -c .)" = 1 ] || { echo "Expected one .onnx file, got: $onnx"; exit 1; }
cp "$onnx" app/src/main/assets/model/model.onnx
cp "$(find build/model -name tokens.txt)" app/src/main/assets/model/tokens.txt
find build/model -type f -exec ls -la {} +

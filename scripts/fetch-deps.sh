#!/usr/bin/env bash
# Downloads what is not kept in git: the speech library, the models, the font and everybody's licences.
set -euo pipefail
cd "$(dirname "$0")/.."
sherpa=https://github.com/k2-fsa/sherpa-onnx
base=$sherpa/releases/download
speech=sherpa-onnx-nemo-ctc-fa-shenava-koochik-v1.0-non-streaming-int8-2026-06-26
segmentation=sherpa-onnx-pyannote-segmentation-3-0
font=https://raw.githubusercontent.com/rastikerdar/vazirmatn/v33.003
main=app/src/main
mkdir -p app/libs $main/assets/{models,licenses} $main/res/font build/{fetched,samples}
downloads=()
get() { curl -fsSL --retry 5 --retry-all-errors "$1" -o "$2" & downloads+=($!); }

get "$base/v2.0.4/sherpa-onnx-2.0.4.aar" app/libs/sherpa-onnx.aar
get "$base/asr-models/$speech.tar.bz2" build/fetched/speech.tar.bz2
get "$base/speaker-segmentation-models/$segmentation.tar.bz2" build/fetched/segmentation.tar.bz2
get "$base/speaker-recongition-models/wespeaker_en_voxceleb_CAM++_LM.onnx" $main/assets/models/voices.onnx

for weight in Regular Medium Bold; do
  get "$font/fonts/ttf/Vazirmatn-$weight.ttf" "$main/res/font/vazirmatn_${weight,,}.ttf"
done
get "$font/OFL.txt" $main/assets/licenses/vazirmatn.txt
get https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v2.0.4/LICENSE $main/assets/licenses/apache-2.0.txt
get https://raw.githubusercontent.com/microsoft/onnxruntime/main/LICENSE $main/assets/licenses/onnxruntime.txt
get https://creativecommons.org/licenses/by/4.0/legalcode.txt $main/assets/licenses/cc-by-4.0.txt
for download in "${downloads[@]}"; do wait "$download"; done # stops at the first that failed

tar xjf build/fetched/speech.tar.bz2 -C build/fetched
tar xjf build/fetched/segmentation.tar.bz2 -C build/fetched
onnx=$(find "build/fetched/$speech" -name '*.onnx')
[ "$(echo "$onnx" | grep -c .)" = 1 ] || { echo "Expected one speech model, got: $onnx"; exit 1; }
# The app unpacks a model once and then knows it by this name: a new model needs a new name.
cp "$onnx" $main/assets/models/koochik-1.0-int8.onnx
cp "$(find "build/fetched/$speech" -name tokens.txt)" $main/assets/models/koochik-1.0-tokens.txt
cp "build/fetched/$segmentation/model.onnx" $main/assets/models/segmentation-3.0.onnx
cp "build/fetched/$segmentation/LICENSE" $main/assets/licenses/pyannote.txt
cp "build/fetched/$speech"/test_wavs/*.wav build/samples
rm -r build/fetched
find $main/assets $main/res/font app/libs build/samples -type f -exec ls -la {} +

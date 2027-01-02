#!/usr/bin/env bash
# Downloads what is not kept in git: the speech library, the models, the font and everybody's licences.
set -euo pipefail
cd "$(dirname "$0")/.."
releases=https://github.com/k2-fsa/sherpa-onnx/releases/download
author=https://huggingface.co/Reza2kn/Shenava-Koochik-v1.0-sherpa-onnx/resolve/8ec923790853cc3e516cbca048dfb8a5b10592d5
segmentation=sherpa-onnx-pyannote-segmentation-3-0
font=https://raw.githubusercontent.com/rastikerdar/vazirmatn/v33.003
main=app/src/main
models=$main/assets/models
licenses=$main/assets/licenses
fetched=build/fetched
mkdir -p app/libs $models $licenses $main/res/font $fetched
downloads=()
get() { curl -fsSL --retry 5 --retry-all-errors "$1" -o "$2" & downloads+=($!); }

get "$releases/v2.0.4/sherpa-onnx-2.0.4.aar" app/libs/sherpa-onnx.aar
get "$author/model.onnx" $fetched/speech.onnx
get "$author/tokens.txt" $models/koochik-1.0-tokens.txt
get "$releases/speaker-segmentation-models/$segmentation.tar.bz2" $fetched/segmentation.tar.bz2
get "$releases/speaker-recongition-models/wespeaker_en_voxceleb_CAM++_LM.onnx" $models/voices.onnx
for weight in Regular Medium Bold; do
  get "$font/fonts/ttf/Vazirmatn-$weight.ttf" "$main/res/font/vazirmatn_${weight,,}.ttf"
done
get "$font/OFL.txt" $licenses/vazirmatn.txt
get https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v2.0.4/LICENSE $licenses/apache-2.0.txt
get https://raw.githubusercontent.com/microsoft/onnxruntime/main/LICENSE $licenses/onnxruntime.txt
get https://creativecommons.org/licenses/by/4.0/legalcode.txt $licenses/cc-by-4.0.txt
for download in "${downloads[@]}"; do wait "$download"; done # stops at the first that failed

# What ends up inside the app must be exactly what was tested.
sha256sum -c --quiet <<END
2c4036266c9bad13a60fb27ce88e6fe69b4847131912105b13e864d7bed3b526  app/libs/sherpa-onnx.aar
6a564b5541920ce1c37bbc91d22e4b3a6838648b9b327eb88997e8db1f90950d  $fetched/speech.onnx
8e192963f6e666dfa5721e5cbd4710bc1ef592460a45f08cefc94b2db16a6954  $models/koochik-1.0-tokens.txt
cbc655c4bead88b20d4b229b84db6084631a1699170d3c8c5ea38bfa3e5ccf53  $fetched/segmentation.tar.bz2
00eddc01af58afef93d870df1138e41711619b4b7c1c505b48106ee003daa833  $models/voices.onnx
END

tar xjf $fetched/segmentation.tar.bz2 -C $fetched
cp $fetched/$segmentation/model.onnx $models/segmentation-3.0.onnx
cp $fetched/$segmentation/LICENSE $licenses/pyannote.txt

# The author's model has 32-bit numbers (459 MB). With 8 bits it is a quarter of that and writes just as well.
# The app unpacks a model once and then knows it by its name: a new model needs a new name.
python3 -m venv $fetched/python
$fetched/python/bin/pip install -q onnx==1.24.0 onnxruntime==1.32.0
$fetched/python/bin/python - $fetched/speech.onnx $models/koochik-1.0-int8.onnx <<END
import sys
from onnxruntime.quantization import QuantType, quantize_dynamic
quantize_dynamic(sys.argv[1], sys.argv[2], weight_type=QuantType.QUInt8)
END
rm -r $fetched
find $main/assets $main/res/font app/libs -type f -exec sha256sum {} +

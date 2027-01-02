#!/usr/bin/env bash
# Makes the recordings for the emulator tests out of the samples published with the speech model.
set -euo pipefail
cd "$(dirname "$0")/.."
command -v ffmpeg > /dev/null || { sudo apt-get update -qq; sudo apt-get install -qq ffmpeg > /dev/null; }
out=e2e/src/main/assets
mkdir -p "$out" build
samples=sherpa-onnx-nemo-ctc-fa-shenava-koochik-v1.0-non-streaming-int8-2026-06-26
curl -fsSL --retry 5 "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$samples.tar.bz2" | tar xj -C build "$samples/test_wavs"
say=build/$samples/test_wavs
# A second person: the same voice, deeper and slower.
other="asetrate=16000*0.78,aresample=16000,atempo=1.15"
ffmpeg -v error -y -i $say/0.wav -i $say/1.wav -filter_complex "
  [0]asplit=3[a][b][c]; [1]asplit=2[d][e];
  [b]$other[b2]; [e]$other[e2];
  [a]apad=pad_dur=0.8[a1]; [b2]apad=pad_dur=0.8[b3]; [d]apad=pad_dur=0.8[d1]; [e2]apad=pad_dur=0.8[e3];
  [a1][b3][d1][e3][c]concat=n=5:v=0:a=1[all]" -map "[all]" build/talk.wav
ffmpeg -v error -y -i build/talk.wav -ar 44100 -ac 2 -c:a aac -b:a 96k $out/talk.m4a
ffmpeg -v error -y -stream_loop 7 -i build/talk.wav -ar 48000 -c:a libmp3lame -b:a 64k $out/long.mp3
ffmpeg -v error -y -i $say/1.wav -c:a libopus -b:a 24k $out/voice.ogg
head -c 50000 /dev/zero > $out/broken.mp3
ls -la $out

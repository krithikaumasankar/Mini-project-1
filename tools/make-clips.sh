#!/usr/bin/env bash
# Generates the labelled clips the benchmark replays.
#
# Real recordings are better, but synthesised speech makes the benchmark reproducible on any
# machine and removes the microphone from the measurement. Requires espeak-ng and ffmpeg.
#
#   ./tools/make-clips.sh [output-dir]
set -euo pipefail

OUT_DIR="${1:-clips}"
WORDS=(left right up down pause go restart faster slower stop)
VOICES=(en-us en-us+f3 en-gb+m3)

mkdir -p "$OUT_DIR"
RAW="$(mktemp -d)/raw.wav"

for word in "${WORDS[@]}"; do
  index=1
  for voice in "${VOICES[@]}"; do
    espeak-ng -v "$voice" -s 140 -w "$RAW" "$word"
    # 400 ms of leading and trailing silence gives the voice activity detector a noise floor to
    # adapt to, and lets it close the utterance the same way it would between two spoken commands.
    ffmpeg -y -loglevel error -i "$RAW" \
      -af "adelay=400|400,apad=pad_dur=0.4,volume=3dB" \
      -ar 16000 -ac 1 "$OUT_DIR/${word}_0${index}.wav"
    index=$((index + 1))
  done
done

echo "Wrote $(ls "$OUT_DIR"/*.wav | wc -l) clips to $OUT_DIR"

#!/usr/bin/env bash
# Shapes raw sounds (ElevenLabs takes, mp3/wav) the way Minecraft's own ambient sounds are made: mono (so the game can
# place them in space), leading silence trimmed, cut to a maximum length, top end softened a little, faded out, levelled.
# Usage: shape-sounds.sh <in dir> <out dir> [max seconds=8]
set -euo pipefail
IN="${1:?in dir}"; OUT="${2:?out dir}"; MAX="${3:-8}"
mkdir -p "$OUT"
for f in "$IN"/*.mp3 "$IN"/*.wav; do
  [ -e "$f" ] || continue
  n=$(basename "${f%.*}")
  len=$MAX
  case "$n" in *crickets*|*wind*|*leaves*|*birds*) len=$((MAX + 4));; *drip*) len=4;; esac
  fade=$(awk -v l="$len" 'BEGIN{print (l > 4 ? 1.5 : 0.8)}')
  ffmpeg -v error -y -i "$f" -af "silenceremove=start_periods=1:start_threshold=-50dB,atrim=0:$len,asetpts=N/SR/TB,\
lowpass=f=9000,highpass=f=35,afade=t=in:d=0.02,afade=t=out:st=$(awk -v l="$len" -v d="$fade" 'BEGIN{print l-d}'):d=$fade,\
loudnorm=I=-20:TP=-2:LRA=11,aresample=44100,pan=mono|c0=0.5*c0+0.5*c1,alimiter=limit=0.6:level=false" -ac 1 -ar 44100 -c:a libvorbis -q:a 4 "$OUT/$n.ogg"
done

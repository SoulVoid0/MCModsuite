#!/usr/bin/env bash
# Builds Terra Vasta's ambient sounds (1.7.0) with ffmpeg alone: synthesized cave drips and echoes, whale song, ice
# cracks and creaks, mountain wind, owls, birds, leaves and crickets, plus three CC0 field recordings from
# OpenGameArt (see CREDITS in the mod). Usage: make-ambience.sh <dir with the downloaded CC0 recordings>
set -euo pipefail
RAW="${1:?folder with crickets_1.mp3, birdchirping071414.wav, dungeon_ambient_1.ogg}"
OUT="$(cd "$(dirname "$0")/.." && pwd)/source/mc/src/main/resources/assets/terravasta/sounds/ambient"
mkdir -p "$OUT"/{cave,ocean,ice,wind,night,day}
SR=44100
enc() { ffmpeg -v error -y "$@"; }
fin="loudnorm=I=-20:TP=-2:LRA=11"
# expr helpers -------------------------------------------------------------------------------------------------------
# rising "plip" (drop hitting water): a=start f0->f1 over 25 ms
plip() { echo "$4*gte(t,$1)*exp(-(t-$1)/0.045)*sin(2*PI*($2*(t-$1)+($3-$2)*pow(min(t-$1,0.025),2)/0.05))"; }
# dispersive down-chirp (ice): a f0 f1 tau decay amp
dch() { echo "$6*gte(t,$1)*exp(-(t-$1)/$5)*sin(2*PI*($3*(t-$1)+($2-$3)*$4*(1-exp(-(t-$1)/$4))))"; }
# windowed glide: a dur f0 f1 amp (sine bump envelope)
glide() { echo "$5*gte(t,$1)*lte(t,$1+$2)*pow(max(0,sin(PI*min(max(t-$1,0),$2)/$2)),1.5)*sin(2*PI*($3*(t-$1)+($4-$3)*pow(t-$1,2)/(2*$2)))"; }
syn() { local name=$1 dur=$2 af=$3; shift 3; enc -f lavfi -i "aevalsrc='$*':s=$SR:d=$dur" -af "$af,$fin" -ac 1 -c:a libvorbis -q:a 3 "$OUT/$name.ogg"; echo "$name"; }

# caves: drips -------------------------------------------------------------------------------------------------------
CAVE="highpass=f=180,lowpass=f=5500,aecho=0.8:0.55:110|230|370|520:0.35|0.25|0.18|0.12"
syn cave/drip1 2.6 "$CAVE,afade=t=out:st=1.9:d=0.7" "$(plip 0.05 800 1900 0.8)"
syn cave/drip2 2.6 "$CAVE,afade=t=out:st=1.9:d=0.7" "$(plip 0.05 1100 2500 0.7)"
syn cave/drip3 3.0 "$CAVE,afade=t=out:st=2.3:d=0.7" "$(plip 0.05 650 1500 0.8)+$(plip 0.62 700 1600 0.5)"
syn cave/drip4 3.2 "$CAVE,afade=t=out:st=2.5:d=0.7" "$(plip 0.05 950 2200 0.7)+$(plip 0.38 1000 2300 0.35)+$(plip 0.84 900 2100 0.45)"
# caves: distant echoes (far drip in a huge hall, a low moan of air, stones settling)
FAR="highpass=f=60,lowpass=f=2200,aecho=0.8:0.7:600|1250|1950|2800:0.45|0.32|0.22|0.14"
syn cave/echo1 7 "$FAR,afade=t=out:st=5.5:d=1.5" "$(plip 0.05 700 1700 0.9)"
syn cave/echo2 9 "lowpass=f=420,aecho=0.8:0.6:500|1100|1800:0.4|0.28|0.18,afade=t=in:d=1.5,afade=t=out:st=6.5:d=2.5" \
  "0.6*sin(PI*t/7)*(1+0.25*sin(2*PI*0.7*t))*(sin(2*PI*(62*t-7*t*t/14))+0.4*sin(4*PI*(62*t-7*t*t/14)))"
enc -f lavfi -i "anoisesrc=c=brown:d=8:a=0.7:r=$SR" -f lavfi -i "aevalsrc='$(plip 0.9 3000 4500 0.5)+$(plip 1.3 2600 4000 0.35)+$(plip 1.55 3400 5000 0.3)':s=$SR:d=8" \
  -filter_complex "[0]lowpass=f=170,afade=t=in:d=0.3,afade=t=out:st=0.6:d=3[r];[1]highpass=f=1500[p];[r][p]amix=inputs=2:normalize=0,aecho=0.8:0.6:450|1000|1700:0.4|0.28|0.18,afade=t=out:st=6:d=2,$fin" \
  -ac 1 -c:a libvorbis -q:a 3 "$OUT/cave/echo3.ogg"; echo cave/echo3
enc -i "$RAW/dungeon_ambient_1.ogg" -af "afade=t=in:d=4,areverse,afade=t=in:d=6,areverse,$fin" -ac 1 -c:a libvorbis -q:a 2 "$OUT/cave/air_rec.ogg"; echo cave/air_rec

# oceans: whale song, far off ---------------------------------------------------------------------------------------
SEA="lowpass=f=1300,highpass=f=80,aecho=0.8:0.7:300|700|1150|1700:0.45|0.33|0.22|0.14"
whale() { echo "$4*pow(sin(PI*min(t,$5)/$5),2)*(sin(2*PI*($1*t-$2*$3/(2*PI)*cos(2*PI*t/$3)+2*sin(2*PI*5*t)/(2*PI*5)))+0.35*sin(4*PI*($1*t-$2*$3/(2*PI)*cos(2*PI*t/$3))))"; }
syn ocean/whale1 9 "$SEA,afade=t=out:st=7:d=2" "$(whale 320 140 5 0.6 5.5)"
syn ocean/whale2 9 "$SEA,afade=t=out:st=7:d=2" "$(whale 240 90 3 0.6 4.2)+$(whale 260 70 2.4 0.4 4.2)*gte(t,4.4)*lte(t,8.6)"
syn ocean/whale3 10 "$SEA,afade=t=out:st=8:d=2" "$(whale 180 60 4 0.7 6.5)"

# frozen oceans: cracks and creaks ----------------------------------------------------------------------------------
ICE="highpass=f=40,lowpass=f=8000,aecho=0.8:0.6:140|360|700:0.45|0.3|0.18"
syn ice/crack1 4 "$ICE,afade=t=out:st=3:d=1" "0.9*sin(2*PI*55*t)*exp(-t/0.35)+$(dch 0 5200 500 0.012 0.18 0.7)+0.6*exp(-t/0.004)*sin(2*PI*2900*t)"
syn ice/crack2 5 "$ICE,afade=t=out:st=4:d=1" "0.8*sin(2*PI*48*t)*exp(-t/0.5)+$(dch 0 4600 420 0.015 0.25 0.6)+$(dch 0.22 3800 380 0.012 0.2 0.4)+$(dch 0.41 4200 400 0.01 0.18 0.3)"
syn ice/crack3 4 "$ICE,afade=t=out:st=3:d=1" "1.0*sin(2*PI*38*t)*exp(-t/0.7)+0.4*sin(2*PI*76*t)*exp(-t/0.3)+$(dch 0.02 2500 200 0.04 0.4 0.5)"
creak() { local f=$1 d=$2 b=$3; echo "0.8*pow(sin(PI*t/$d),2)*pow(abs(sin(PI*($f*t+0.4*$f*$d/(2*PI)*(1-cos(2*PI*t/$d))+3*sin(2*PI*0.9*t)))),24)"; }
syn ice/creak1 4 "bandpass=f=520:width_type=q:w=2,lowpass=f=1800,aecho=0.8:0.5:120|300:0.35|0.2,afade=t=out:st=3.2:d=0.8" "$(creak 38 3.2 0)"
syn ice/creak2 5 "bandpass=f=380:width_type=q:w=2,lowpass=f=1500,aecho=0.8:0.5:150|340:0.35|0.2,afade=t=out:st=4:d=1" "$(creak 26 4.3 0)"
syn ice/creak3 4 "bandpass=f=700:width_type=q:w=2.5,lowpass=f=2200,aecho=0.8:0.5:100|260:0.35|0.2,afade=t=out:st=3:d=1" "$(creak 52 2.8 0)"

# mountain tops: wind whistling ------------------------------------------------------------------------------------
windgen() { local name=$1 bp=$2 wf=$3 wa=$4; enc -f lavfi -i "anoisesrc=c=pink:d=12:a=0.8:r=$SR" \
  -f lavfi -i "aevalsrc='$wa*(sin(2*PI*($wf*t-260*3.1/(2*PI)*cos(2*PI*t/3.1)-70*0.9/(2*PI)*cos(2*PI*t/0.9))))':s=$SR:d=12" \
  -filter_complex "[0]bandpass=f=$bp:width_type=q:w=0.9,volume=eval=frame:volume='0.25+0.75*pow(sin(PI*t/12),2)*(0.55+0.45*sin(2*PI*t/2.7))'[n];[1]volume=eval=frame:volume='pow(sin(PI*t/12),3)*(0.5+0.5*sin(2*PI*t/2.7))'[w];[n][w]amix=inputs=2:normalize=0,afade=t=in:d=2,afade=t=out:st=9:d=3,$fin" \
  -ac 1 -c:a libvorbis -q:a 3 "$OUT/wind/$name.ogg"; echo "wind/$name"; }
windgen whistle1 650 1150 0.18
windgen whistle2 900 1450 0.14
windgen whistle3 450 820 0.22

# land at night: owls and crickets -----------------------------------------------------------------------------------
NIGHT="lowpass=f=1400,highpass=f=150,aecho=0.8:0.45:220|480:0.3|0.18"
syn night/owl1 3.5 "$NIGHT,afade=t=out:st=2.8:d=0.7" "$(glide 0.1 0.38 400 370 0.8)+$(glide 0.62 0.22 395 375 0.6)+$(glide 0.95 0.6 405 355 0.8)"
syn night/owl2 3.5 "$NIGHT,afade=t=out:st=2.8:d=0.7" "$(glide 0.1 0.5 340 320 0.8)+$(glide 1.0 0.3 345 325 0.6)+$(glide 1.42 0.3 345 325 0.6)"
syn night/crickets_synth 8 "highpass=f=2500,lowpass=f=7000,aecho=0.8:0.3:90:0.2,afade=t=in:d=1,afade=t=out:st=6.5:d=1.5" \
  "0.5*sin(2*PI*4600*t)*pow(abs(sin(PI*34*t)),6)*gt(sin(2*PI*2.1*t),0.25)+0.3*sin(2*PI*4250*t)*pow(abs(sin(PI*29*t)),6)*gt(sin(2*PI*1.6*t+1),0.3)"
enc -stream_loop 1 -i "$RAW/crickets_1.mp3" -af "afade=t=in:d=2,areverse,afade=t=in:d=3,areverse,$fin" -ac 1 -c:a libvorbis -q:a 3 "$OUT/night/crickets_rec.ogg"; echo night/crickets_rec

# land by day: birds and leaves --------------------------------------------------------------------------------------
DAY="highpass=f=1200,lowpass=f=9500,aecho=0.8:0.3:70|160:0.2|0.12"
syn day/birds1 3 "$DAY,afade=t=out:st=2.4:d=0.6" "$(glide 0.1 0.07 3200 5000 0.6)+$(glide 0.2 0.07 5000 3400 0.6)+$(glide 0.33 0.06 3400 5200 0.5)+$(glide 0.42 0.08 5200 3000 0.5)+$(glide 0.62 0.05 3600 4800 0.45)+$(glide 0.7 0.12 4800 2800 0.5)"
syn day/birds2 3 "$DAY,afade=t=out:st=2.4:d=0.6" "0.5*gte(t,0.1)*lte(t,0.95)*pow(max(0,sin(PI*min(max(t-0.1,0),0.85)/0.85)),1.2)*sin(2*PI*4000*t+3*sin(2*PI*42*t))+$(glide 1.2 0.18 4600 3600 0.5)+$(glide 1.45 0.18 4600 3600 0.45)"
syn day/birds3 3 "$DAY,afade=t=out:st=2.4:d=0.6" "$(glide 0.1 0.22 4500 3200 0.6)+$(glide 0.42 0.3 3300 3100 0.5)+$(glide 1.3 0.22 4500 3200 0.5)+$(glide 1.62 0.3 3300 3100 0.45)"
enc -i "$RAW/birdchirping071414.wav" -af "afade=t=in:d=0.2,areverse,afade=t=in:d=0.4,areverse,$fin" -ac 1 -c:a libvorbis -q:a 3 "$OUT/day/birds_rec.ogg"; echo day/birds_rec
for i in 1 2; do enc -f lavfi -i "anoisesrc=c=pink:d=7:a=0.7:r=$SR:seed=$i" -af "highpass=f=700,lowpass=f=5500,volume=eval=frame:volume='pow(sin(PI*t/7),2)*(0.6+0.4*sin(2*PI*t/(1.3+$i*0.4)))',afade=t=in:d=1,afade=t=out:st=5.5:d=1.5,$fin" -ac 1 -c:a libvorbis -q:a 3 "$OUT/day/leaves$i.ogg"; echo "day/leaves$i"; done

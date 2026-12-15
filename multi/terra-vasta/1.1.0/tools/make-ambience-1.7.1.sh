#!/usr/bin/env bash
# Builds Terra Vasta 1.7.1's ambience from the CC0 Freesound pool (SOUND_SOURCES.md): a few complementary picks per
# setting, cut by cut-sounds.mjs. Usage: make-ambience-1.7.1.sh <found dir (cat/id.ext)> <out sounds/ambient dir>
set -uo pipefail
IN="${1:?found dir}"; OUT="${2:?out dir}"
CJS="$(dirname "$0")/cut-sounds.mjs"; CUT() { node "$CJS" "$@"; }
src() { ls "$IN"/*/"$1".* 2>/dev/null | head -1; }
n=0
loop() { # loop <dir/name> <id> [seconds]
  local s; s=$(src "$2"); [ -n "$s" ] || { echo "MISSING $2 (for $1)"; return; }
  mkdir -p "$OUT/$(dirname "$1")"; CUT loop "$s" "$OUT/$1.ogg" "${3:-30}" 3 || echo "FAILED $2 (for $1)"
}
shots() { # shots <dir/prefix> <id> <count> <seconds> [gap]
  local s; s=$(src "$2"); [ -n "$s" ] || { echo "MISSING $2 (for $1)"; return; }
  mkdir -p "$OUT/$(dirname "$1")"; CUT shots "$s" "$OUT/$1" "$3" "$4" "${5:-2}" || echo "FAILED $2 (for $1)"
}

# Caves: a faint bed, intermittent drips, distant echoes and rumbles on their own clock.
loop bed/cave1 398830; loop bed/cave2 421826; loop bed/cave3 565143
shots cave/drip_a 842164 1 1.5; shots cave/drip_b 818888 3 2 1; shots cave/drip_c 177958 2 2.5 1
shots cave/drip_d 607071 2 2.5 1; shots cave/drip_e 162116 2 3 1
shots cave/echo_a 476318 1 6; shots cave/echo_b 648668 1 8; shots cave/echo_c 721433 1 6; shots cave/echo_d 609161 1 7

# Ocean: shore waves, water passing a boat on open water, submerged (plays as the vanilla underwater loop).
loop bed/shore1 578524; loop bed/shore2 352356; loop bed/shore3 457956
loop bed/boat1 852108; loop bed/boat2 667410; loop bed/boat3 260263
loop underwater/loop1 504641; loop underwater/loop2 366159; loop underwater/loop3 862788

# Whales: the one real recording, cut into separate calls.
shots ocean/whale_a 82325 3 6 3; shots ocean/whale_b 88449 1 5

# Frozen oceans: a quiet bed under the ice, low creaks, sharper cracks.
loop bed/ice1 790541; loop bed/ice2 818918
shots ice/creak_a 724415 3 3 1; shots ice/creak_b 843827 2 3 1; shots ice/creak_c 818918 2 3 1
shots ice/crack_a 737896 3 3 1; shots ice/crack_b 837154 2 3 1; shots ice/crack_c 342546 2 2.5 1

# Mountains: exposed wind with whistles.
loop bed/wind1 849302; loop bed/wind2 165526; loop bed/wind3 686064; loop bed/wind4 817187

# Land by day: forest, meadow, marsh, mountain mornings.
loop bed/forest1 488328; loop bed/forest2 275989; loop bed/forest3 753418
loop bed/meadow1 729234; loop bed/meadow2 815552; loop bed/meadow3 857809
loop bed/marsh1 398847
loop bed/alpine1 757868; loop bed/alpine2 745273

# Land by night: crickets on dry land, frogs in wet areas, quiet cold forests, owls.
loop bed/crickets1 750874; loop bed/crickets2 751465; loop bed/crickets3 328293
loop bed/frogs1 868745; loop bed/frogs2 645705; loop bed/frogs3 826445
loop bed/night_quiet1 776080; loop bed/night_quiet2 708611
shots night/owl_a 871237 2 4 2; shots night/owl_b 745208 2 4 2; shots night/owl_c 151241 2 4 2

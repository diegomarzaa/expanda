#!/usr/bin/env bash
# Caption the takes from scenes.py. Writes MP4s to outputs/launch and GIFs to docs/media.
set -euo pipefail
cd "$(dirname "$0")/../.."
out=outputs/launch
font=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf
render() {
  local lang=$1 a b c d
  if [[ $lang == es ]]; then a='Escribe un atajo'; b='Retroceso para deshacer'; c='Rellena una plantilla'; d='Transforma el texto'
  else a='Type a shortcut'; b='Backspace to undo'; c='Fill in a template'; d='Transform the text'; fi
  local j="$out/scenes-$lang.json" undo form action end
  undo=$(jq .undo "$j"); form=$(jq .form "$j"); action=$(jq .action "$j"); end=$(jq .end "$j")
  local vf="fps=24,crop=720:1232:0:48,pad=720:1344:0:112:color=0x201932"
  for row in "0 $undo $a" "$undo $form $b" "$form $action $c" "$action 99 $d"; do
    read -r s e text <<< "$row"
    vf+=",drawtext=fontfile=$font:text='$text':fontsize=42:x=(w-text_w)/2:y=36:fontcolor=white:enable='gte(t,$s)*lt(t,$e)'"
  done
  ffmpeg -y -v error -i "$out/scenes-$lang.mp4" -t "$end" -vf "$vf" -an -c:v libx264 -threads 4 -crf 18 -pix_fmt yuv420p -movflags +faststart "$out/expanda-apps-$lang.mp4"
}
gif() { # start, end, file
  ffmpeg -y -v error -ss "$1" -to "$2" -i "$out/expanda-apps-en.mp4" -filter_complex \
    'fps=10,scale=400:-2:flags=lanczos,split[a][b];[a]palettegen=max_colors=96[p];[b][p]paletteuse=dither=none' -loop 0 "$3"
}
render en & render es & wait
form=$(jq .form "$out/scenes-en.json")
gif 0.8 "$form" docs/media/expanda-beta.gif &
gif "$form" 99 docs/media/expanda-form-action.gif &
wait

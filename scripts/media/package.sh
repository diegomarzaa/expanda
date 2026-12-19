#!/usr/bin/env bash
# Publish only the four top-level tabs. Test snippets is used for the video.
set -euo pipefail
cd "$(dirname "$0")/../.."
out=outputs/launch
for lang in en-US es-ES; do
  src="$out/screens"
  [[ $lang == es-ES ]] && src="$out/screens-es"
  dest="fastlane/metadata/android/$lang/images/phoneScreenshots"
  mkdir -p "$dest"
  for i in 1 2 3 4; do
    convert "$src/$i-"*.png -strip -sampling-factor 4:4:4 -quality 96 "$dest/$i.jpg"
  done
done
# Use the actual recording and keep the editor and trigger visible at mobile feed widths.
for lang in en es; do
  title='Type a shortcut'
  result='Get the full reply'
  undo='Backspace to undo'
  end='Try the Android beta'
  if [[ $lang == es ]]; then
    title='Escribe un atajo'
    result='Aparece tu respuesta'
    undo='Retroceso para deshacer'
    end='Prueba la beta en Android'
  fi
  font=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf
  vf="fps=24,crop=720:398:0:48,pad=720:720:0:160:color=0x201932"
  vf+=",drawtext=fontfile=$font:text='Expanda   /   0.4.1 beta':fontsize=22:x=32:y=24:fontcolor=0xcabafa"
  for row in "0 2.95 $title" "2.95 4.95 $result" "4.95 6.95 $undo" "6.95 10 $end"; do
    read -r start stop caption <<< "$row"
    vf+=",drawtext=fontfile=$font:text='$caption':fontsize=41:x=30:y=79:fontcolor=white:enable='gte(t,$start)*lt(t,$stop)'"
  done
  vf+=",drawtext=fontfile=$font:text='github.com/diegomarzaa/expanda':fontsize=27:x=(w-text_w)/2:y=619:fontcolor=0xe6dfff"
  ffmpeg -y -v error -filter_threads 1 -i "$out/demo.mp4" -t 9.5 -vf "$vf" -an -c:v libx264 -threads 2 -crf 17 -pix_fmt yuv420p -movflags +faststart "$out/expanda-$lang.mp4"
done
ffmpeg -y -v error -filter_complex_threads 1 -i "$out/expanda-en.mp4" -filter_complex 'fps=10,scale=540:-2:flags=lanczos,split[a][b];[a]palettegen[p];[b][p]paletteuse=dither=bayer' -loop 0 docs/media/expanda-beta.gif

"""Record a synthetic trigger, undo, and re-expansion inside Test snippets."""
from capture import OUT, adb, shell, tree, shot
import subprocess as sp
import time

nodes = tree()
if not any(n["text"]=="Test snippets" for n in nodes): raise RuntimeError("Open Test snippets first")
shell("input","tap",440,610)
shell("input","keyevent","KEYCODE_MOVE_END")
video="/data/local/tmp/expanda-media.mp4"
record=sp.Popen(["adb","-s","emulator-5580","shell","screenrecord","--size","720x1280","--time-limit","14",video])
time.sleep(1.3)
for k in ["SEMICOLON","H","E","L","L","O"]:
    shell("input","keyevent","KEYCODE_"+k)
    time.sleep(.28)
time.sleep(1.8)
shell("input","keyevent","KEYCODE_DEL")
time.sleep(1.7)
shell("input","keyevent","KEYCODE_DEL")
shell("input","keyevent","KEYCODE_O")
time.sleep(1)
shot("5-test")
record.wait(timeout=25)
if record.returncode: raise RuntimeError("screenrecord failed")
adb("pull",video,OUT.parent/"demo.mp4")

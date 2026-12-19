"""Record Expanda inside the AOSP Messaging app on the isolated ExpandaMedia AVD.

Load scenes.yml as the app's base.yml and turn on All actions first. Every name is fictional.
Never dump the UI while recording: uiautomator disconnects accessibility overlays.
"""
import json, subprocess as sp, time
from capture import ES, OUT, adb, shell, tap, tree

T = {"short": ";tarde", "form": ";cita", "fields": ("Sam", "viernes", "10:30")} if ES else \
    {"short": ";late", "form": ";meet", "fields": ("Sam", "Friday", "10:30")}
VIDEO = "/data/local/tmp/expanda-scenes.mp4"

def typ(text):
    for c in text:
        shell("input", "text", "\\;" if c == ";" else c)
        time.sleep(.07)
def clear():
    shell("input", "keycombination", "113", "29")
    shell("input", "keyevent", "KEYCODE_DEL")

shell("cmd", "locale", "set-app-locales", "dev.diego.expanda", "--locales", "es-ES" if ES else "en-US")
shell("am", "force-stop", "com.android.messaging")
shell("am", "start", "-a", "android.intent.action.SENDTO", "-d", "sms:5550142")
time.sleep(2)
tap(next(n for n in tree() if n["resource-id"].endswith("compose_message_text")))
time.sleep(1)
clear()  # Messaging keeps drafts between takes.
time.sleep(1)
rec = sp.Popen(["adb", "-s", "emulator-5580", "shell", "screenrecord", "--size", "720x1280",
                "--bit-rate", "6000000", "--time-limit", "60", VIDEO])
start, marks = time.time(), {}
def mark(name): marks[name] = round(time.time() - start, 2)
time.sleep(1.2)
mark("type"); typ(T["short"]); mark("reply"); time.sleep(2)
shell("input", "keyevent", "KEYCODE_DEL"); mark("undo"); time.sleep(1.8)
clear(); mark("form"); typ(T["form"]); time.sleep(1.3)
shell("input", "tap", 540, 655)
time.sleep(.7)  # The keyboard pushes the form up.
for i, value in enumerate(T["fields"]):
    if i: shell("input", "keyevent", "KEYCODE_TAB")
    typ(value)
time.sleep(.6)
shell("input", "tap", 891, 1071); mark("filled"); time.sleep(2.4)
mark("action"); typ(",uu"); mark("done"); time.sleep(2.4); mark("end")
sp.run(["adb", "-s", "emulator-5580", "shell", "pkill", "-INT", "screenrecord"])
rec.wait()
name = "scenes-es" if ES else "scenes-en"
adb("pull", VIDEO, OUT.parent / (name + ".mp4"))
(OUT.parent / (name + ".json")).write_text(json.dumps(marks, indent=1))
print(marks)

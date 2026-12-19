"""Store captures from the isolated ExpandaMedia AVD. Never selects a phone."""
import os, re, subprocess as sp, time, xml.etree.ElementTree as ET
from pathlib import Path

ES = os.getenv("LANGUAGE_TAG") == "es-ES"
OUT = Path("outputs/launch") / ("screens-es" if ES else "screens")
OUT.mkdir(exist_ok=True, parents=True)
def adb(*args):
    return sp.check_output(["adb","-s","emulator-5580",*map(str,args)], timeout=25)

if adb("emu","avd","name").splitlines()[0] != b"ExpandaMedia":
    raise SystemExit("Expected the dedicated media AVD")
def shell(*args):
    return adb("shell",*args).decode().strip()
def tree():
    for _ in range(3):
        data = adb("exec-out","uiautomator","dump","/dev/tty")
        if b"</hierarchy>" in data:
            return [n.attrib for n in ET.fromstring(data[:data.index(b"</hierarchy>")+12]).iter("node")]
        time.sleep(1)
    raise RuntimeError("UI not idle")
def label(n):
    return n["text"] or n["content-desc"]
def labels():
    return [label(n)[:38] for n in tree() if label(n)][:30]
def tap(n):
    x,y,r,b=map(int,re.findall(r'\d+',n["bounds"]))
    shell("input","tap",(x+r)//2,(y+b)//2)
    time.sleep(.8)
def shot(name):
    time.sleep(.6)
    (OUT/(name+".png")).write_bytes(adb("exec-out","screencap","-p"))
def main():
    shell("cmd","locale","set-app-locales","dev.diego.expanda","--locales","es-ES" if ES else "en-US")
    shell("am","start","-W","-f","0x10008000","-n","dev.diego.expanda/.MainActivity")
    shell("settings","put","secure","enabled_accessibility_services","dev.diego.expanda/dev.diego.expanda.service.ExpansionAccessibilityService")
    shell("settings","put","secure","accessibility_enabled",1)
    time.sleep(2)
    shell("am","start","-W","-f","0x10008000","-n","dev.diego.expanda/.MainActivity")
    names=("Snippets","Acciones","Plugins","Ajustes") if ES else ("Snippets","Actions","Plugins","Settings")
    for _ in range(6):
        nodes=tree()
        nav={label(n):n for n in nodes if label(n) in names}
        if len(nav)==4: break
        tap(next(n for n in nodes if label(n) in ("Skip","Omitir","Ahora no","Continuar","Not now","Continue","I've configured it")))
    else: raise RuntimeError("Navigation missing")
    for i,k in enumerate(("Snippets","Actions","Plugins","Settings"),1):
        tap(nav[names[i-1]])
        nodes=tree()
        if not any(n['package']=='dev.diego.expanda' for n in nodes): raise RuntimeError(k)
        shot(str(i)+"-"+k.lower())
        print(k,flush=True)
    tap(nav["Snippets"])
    tap(next(n for n in tree() if label(n) in ("Test snippets","Probar snippets")))
    shot("5-test")
if __name__=="__main__":
    main()

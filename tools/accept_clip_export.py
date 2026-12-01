"""Exercise clip export from the signed Android UI after accept_signed_apk prepared local media."""
import argparse
import re
import shutil
import subprocess
from pathlib import Path
import accept_signed_apk as ui


def tap(node):
    x1,y1,x2,y2 = map(int,re.findall(r"\d+",node.get("bounds")))
    ui.shell("input","tap",(x1+x2)//2,(y1+y2)//2)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--evidence",type=Path,required=True)
    parser.add_argument("--sha256",required=True)
    args=parser.parse_args()
    ui.OUT=args.evidence
    import json
    previous=json.loads((ui.OUT/"result.json").read_text())
    assert previous["apk_sha256"]==args.sha256 and previous["result"]=="PASS"
    ui.shell("settings","put","system","font_scale","1.0")
    ui.shell("wm","user-rotation","lock","0")
    ui.shell("am","force-stop",ui.PACKAGE)
    ui.shell("cmd","locale","set-app-locales",ui.PACKAGE,"--user","0","--locales","en")
    ui.start()
    ui.click("nav_files")
    ui.click("Video")
    video=next(n for n in ui.window().iter("node") if n.get("text","").replace("\u200b","").endswith(".mp4"))
    tap(video)
    ui.click("Export a clip")
    ui.click("Export a clip",scroll=True)
    time_fields=[n for n in ui.window().iter("node") if n.get("class")=="android.widget.EditText"]
    assert len(time_fields)==2
    tap(time_fields[1])
    ui.shell("input","text","3")
    ui.shell("input","keyevent","KEYCODE_BACK")
    # Use the enabled button below the edit fields, not the dialog title.
    options=[n for n in ui.window().iter("node") if n.get("text")=="Export a clip" and n.get("enabled")=="true"]
    tap(options[-1])
    before=ui.files()
    ui.shell("svc","wifi","disable")
    ui.shell("svc","data","disable")
    try:
        ui.click("offline_start",scroll=True)
        result=ui.new_file(before,".mp3")
        target=ui.OUT/"local-clip.mp3"
        ui.adb("pull",result,target)
        if shutil.which("ffprobe"):
            length=float(subprocess.check_output(["ffprobe","-v","error","-show_entries","format=duration",
                     "-of","default=nw=1:nk=1",str(target)],text=True))
        else:
            from mutagen.mp3 import MP3
            info=MP3(target).info
            assert info.layer==3
            length=info.length
        assert 2.7 <= length <= 3.4, length
        (ui.OUT/"clip-result.json").write_text(json.dumps({"apk_sha256":args.sha256,"offline":True,
                    "requested_seconds":3,"output_seconds":length,"result":"PASS"},indent=2)+"\n")
        print("Offline clip duration:",length,flush=True)
    finally:
        ui.shell("svc","wifi","enable")
        ui.shell("svc","data","enable")


if __name__=="__main__":
    main()

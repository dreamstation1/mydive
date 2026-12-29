"""Goes through the set-up on a Korean emulator with a pretend key, and takes a picture of each step."""
import json, re, subprocess, threading, time, xml.etree.ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

def adb(*a): return subprocess.run(["adb", *a], capture_output=True, timeout=90).stdout
def sh(c): return adb("shell", c).decode(errors="replace")
marks = {}
def shot(name, box=None):
    open(f"out/guide-{name}.png", "wb").write(adb("exec-out", "screencap", "-p"))
    marks[name] = box; json.dump(marks, open("out/marks.json", "w")); print("shot", name, box, flush=True)
def nodes():
    sh("uiautomator dump /sdcard/ui.xml")
    try: return list(ET.fromstring(sh("cat /sdcard/ui.xml")).iter("node"))
    except ET.ParseError: return []
def find(*words, limit=20, scroll=False):
    end = time.time() + limit
    while time.time() < end:
        for n in nodes():
            said = (n.get("text") or "") + "|" + (n.get("content-desc") or "") + ("|PASSWORD" if n.get("password") == "true" else "")
            if any(w in said for w in words): return list(map(int, re.findall(r"\d+", n.get("bounds"))))
        if scroll: sh("input swipe 540 1700 540 900 300"); time.sleep(.8)
    print("NOT FOUND", words, [n.get("text") or n.get("content-desc") for n in nodes() if n.get("text") or n.get("content-desc")], flush=True)
def tap(b):
    if b: sh(f"input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}")
    time.sleep(2)

class Claude(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self): self.send_response(200); self.end_headers(); self.wfile.write(b'{"data":[]}')
    def do_POST(self):
        turn = len(json.loads(self.rfile.read(int(self.headers["content-length"])))["messages"]) // 2
        self.send_response(200); self.end_headers()
        def send(e): self.wfile.write(f"data: {json.dumps(e)}\n\n".encode()); self.wfile.flush()
        send({"type": "message_start", "message": {"usage": {}}})
        steps = [("open_app", {"name": "유튜브"}), ("wait", {"seconds": 9})] if turn == 0 else []
        for n, (tool, given) in enumerate(steps):
            send({"type": "content_block_start", "index": n, "content_block": {"type": "tool_use", "id": f"t{n}", "name": tool, "input": {}}})
            send({"type": "content_block_delta", "index": n, "delta": {"type": "input_json_delta", "partial_json": json.dumps(given)}})
            send({"type": "content_block_stop", "index": n})
        if not steps:
            send({"type": "content_block_start", "index": 0, "content_block": {"type": "text", "text": "유튜브 열었어."}})
            send({"type": "content_block_stop", "index": 0})
        send({"type": "message_delta", "delta": {"stop_reason": "tool_use" if steps else "end_turn"}})
threading.Thread(target=ThreadingHTTPServer(("0.0.0.0", 8900), Claude).serve_forever, daemon=True).start()

print("language", sh("getprop persist.sys.locale"))
sh("am start -n app.mydive/.Main"); time.sleep(4)
key = find("PASSWORD"); shot("01-first", key)
tap(key); sh("input text pretend-key-123"); sh("input keyevent 4"); time.sleep(1)
save = find("키 저장"); shot("02-key", save)
tap(save); shot("03-saved", find("들어 있어"))
# What a phone does to apps that didn't come from the store
sh("appops set app.mydive ACCESS_RESTRICTED_SETTINGS deny")
go = find("접근성 설정 열기"); shot("04-access", go); tap(go)
row = find("My Dive", scroll=True); shot("05-list", row); tap(row)
shot("06-blocked", find("확인", "닫기", limit=6))
sh("am force-stop com.android.settings"); sh("am start -n app.mydive/.Main"); time.sleep(2)
go = find("앱 정보 열기"); shot("07-info", go); tap(go)
more = find("옵션 더보기", "More options"); shot("08-dots", more); tap(more)
allow = find("제한된 설정 허용", limit=6); shot("09-allow", allow); tap(allow)
sh("appops set app.mydive ACCESS_RESTRICTED_SETTINGS allow"); sh("am force-stop com.android.settings")
sh("am start -n app.mydive/.Main"); time.sleep(2); tap(find("접근성 설정 열기")); tap(find("My Dive", scroll=True))
use = find("My Dive 사용", "Use My Dive"); shot("10-switch", use); tap(use)
yes = find("허용", limit=8); shot("11-confirm", yes); tap(yes); time.sleep(2)
sh("am force-stop com.android.settings"); sh("am start -n app.mydive/.Main"); time.sleep(3)
mic = find("마이크 허용"); time.sleep(3); shot("12-mic", mic); tap(mic)
ok = find("앱 사용 중에만 허용", "While using"); shot("13-micask", ok); tap(ok)
note = find("허용", limit=6); shot("14-note", note); tap(note); time.sleep(4)
shot("15-ready")
sh("input keyevent 3"); time.sleep(3); shot("16-home")
def bar():
    for block in re.split(r"\n  Window #\d+ ", sh("dumpsys window windows"))[1:]:
        if re.search(r"ty=(ACCESSIBILITY_OVERLAY|2032)\b", block) and "NOT_TOUCHABLE" not in block and "mydive" in block:
            f = re.search(r"[ m][fF]rame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block)
            if f: return list(map(int, f.groups()))
marks["16-home"] = bar(); tap(bar()); sh("input text youtube"); time.sleep(1.5)
b = bar(); send = [b[2] - 290, b[1] + 25, b[2] - 30, b[1] + 145] if b else None
shot("17-write", send); tap(send); time.sleep(4); shot("18-busy", bar()); time.sleep(9); shot("19-done", bar())

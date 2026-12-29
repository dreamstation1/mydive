"""Drives the real app on an emulator, against a pretend Claude. Usage: check.py <name>"""
import json, re, subprocess, sys, threading, time, xml.etree.ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

name = sys.argv[1]
seen, broken, bad = [], threading.Event(), []

def adb(*a, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=60)
    return r.stdout if binary else r.stdout.decode(errors="replace")
def sh(c): return adb("shell", c)
def shot(what): open(f"out/{name}-{what}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))
def ok(what, good, more=""):
    print(("ok   " if good else "FAIL ") + what, more if not good else "", flush=True)
    if not good: bad.append(what)
def until(test, limit=20):
    end = time.time() + limit
    while time.time() < end:
        r = test()
        if r: return r
        time.sleep(.3)
    return None

def script(turn, w, h):
    at = lambda x, row: {"x": int(w * x), "y": int(h * row)}
    return {
        0: [("open_app", {"name": "표적"})],
        1: [("wait", {"seconds": 4}), ("tap", at(.4, .1)), ("type", {"text": "안녕 abc", "enter": True}), ("press", {"button": "back"}), ("tap", at(.93, .345))],
        2: [("tap", at(.4, .1)), ("type", {"text": "다시", "replace": True}), ("tap", at(.3, .25))],
        3: [("press", {"button": "back"}), ("tap", at(.4, .5)), ("type", {"text": "hunter2"}), ("press", {"button": "home"})],
        4: [("press", {"button": "back"}), ("swipe", {"from_x": w // 2, "from_y": int(h * .78), "to_x": w // 2, "to_y": int(h * .62)}), ("long_press", at(.3, .88)), ("tap", {"x": w * 3, "y": 5})],
        5: [("open_app", {"name": "없는앱"})],
        6: [("ask_owner", {"question": "표적에 3,000원을 보낼까?"})],
        7: [],
    }[turn]

class Claude(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def reply(self, status, body):
        body = json.dumps(body).encode()
        self.send_response(status); self.send_header("content-length", str(len(body))); self.end_headers(); self.wfile.write(body)
    def do_GET(self):
        good = self.headers["x-api-key"] == "pretend-key-123"
        self.reply(200 if good else 401, {"data": []} if good else {"error": {"message": "invalid x-api-key"}})
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers["content-length"])))
        seen.append(body)
        turn = len(body["messages"]) // 2
        words = body["messages"][0]["content"][0]["text"].split("The owner says: ")[-1]
        w, h = map(int, re.findall(r"(\d+) by (\d+) pixels", json.dumps(body["messages"][-1]))[-1])
        self.send_response(200); self.send_header("content-type", "text/event-stream"); self.send_header("connection", "close"); self.end_headers()
        def send(e): self.wfile.write(f"event: {e['type']}\ndata: {json.dumps(e, ensure_ascii=False)}\n\n".encode()); self.wfile.flush()
        send({"type": "message_start", "message": {"usage": {"input_tokens": 1000, "output_tokens": 1}}})
        if "777" in words:
            try:
                for _ in range(60): send({"type": "ping"}); time.sleep(.5)
            except OSError: broken.set()
            return
        send({"type": "content_block_start", "index": 0, "content_block": {"type": "thinking", "thinking": "", "signature": ""}})
        send({"type": "content_block_delta", "index": 0, "delta": {"type": "signature_delta", "signature": f"sig/{turn}=="}})
        send({"type": "content_block_stop", "index": 0})
        steps = script(turn, w, h)
        for n, (tool, given) in enumerate(steps, 1):
            send({"type": "content_block_start", "index": n, "content_block": {"type": "tool_use", "id": f"t{turn}_{n}", "name": tool, "input": {}}})
            raw = json.dumps(given, ensure_ascii=False)
            for part in (raw[:7], raw[7:]): send({"type": "content_block_delta", "index": n, "delta": {"type": "input_json_delta", "partial_json": part}})
            send({"type": "content_block_stop", "index": n})
        if not steps:
            send({"type": "content_block_start", "index": 1, "content_block": {"type": "text", "text": ""}})
            send({"type": "content_block_delta", "index": 1, "delta": {"type": "text_delta", "text": "다 했어, 3,000원 보냈어."}})
            send({"type": "content_block_stop", "index": 1})
        send({"type": "message_delta", "delta": {"stop_reason": "tool_use" if steps else "end_turn"}, "usage": {"output_tokens": 100}})
        send({"type": "message_stop"})

threading.Thread(target=ThreadingHTTPServer(("0.0.0.0", 8900), Claude).serve_forever, daemon=True).start()

def nodes():
    sh("uiautomator dump /sdcard/ui.xml")
    try: return list(ET.fromstring(sh("cat /sdcard/ui.xml")).iter("node"))
    except ET.ParseError: return []
def press(test):
    def find():
        for n in nodes():
            if test(n):
                a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
                sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); return True
    return until(find, 25)
def bar():
    """Where our bar is: the overlay of ours that isn't the whole screen."""
    for block in re.split(r"\n  Window #\d+ ", sh("dumpsys window windows"))[1:]:
        if not re.search(r"ty=(ACCESSIBILITY_OVERLAY|2032)\b", block) or "NOT_TOUCHABLE" in block or "mydive" not in block: continue
        f = re.search(r"[ m][fF]rame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block)
        if f: return tuple(map(int, f.groups()))
def log(): return adb("logcat", "-d", "-s", "TARGET:I", "-v", "raw")
unit = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160
dp = lambda n: int(n * unit)

# The owner sets it up
sh("am start -n app.mydive/.Main"); time.sleep(3); shot("1-setup")
for key, right in (("wrong-key-000", False), ("pretend-key-123", True)):
    ok(f"field found for {key}", press(lambda n: n.get("password") == "true"))
    sh("input text " + key); sh("input keyevent 4"); time.sleep(1)
    ok("save pressed", press(lambda n: n.get("text") == "키 저장")); time.sleep(2.5)
    has = any("들어 있어" in (n.get("text") or "") for n in nodes())
    ok(f"{key} {'kept' if right else 'refused'}", has == right)
prefs = sh("run-as app.mydive cat shared_prefs/mydive.xml 2>&1")
ok("the key isn't readable", "pretend-key" not in prefs)
sh("pm grant app.mydive android.permission.RECORD_AUDIO"); sh("pm grant app.mydive android.permission.POST_NOTIFICATIONS")
sh("settings put secure enabled_accessibility_services app.mydive/app.mydive.Pilot; settings put secure accessibility_enabled 1")
found = until(bar)
if not found:
    for block in re.split(r"\n  Window #\d+ ", sh("dumpsys window windows")): print("WINDOW", block[:1500] if "ACCESSIBILITY" in block or "2032" in block or "mydive" in block else block[:80])
ok("the dot shows", found); time.sleep(2); shot("2-ready")
sh("input keyevent 3"); time.sleep(2); shot("3-dot")
if bad: sys.exit(1)

def request(words):
    a, b, c, d = bar(); sh(f"input tap {(a + c) // 2} {(b + d) // 2}")
    until(lambda: bar()[2] - bar()[0] > dp(200)); time.sleep(1.5)
    a, b, c, d = bar(); ok("the field is above the keyboard", d < int(re.findall(r"x(\d+)", sh("wm size"))[-1]) * .45, f"{b}-{d}")
    sh("input text " + words); time.sleep(.7); shot("4-open-" + words)
    a, b, c, d = bar(); sh(f"input tap {c - dp(45)} {b + dp(32)}")
request("test")
ok("it asked before paying", until(lambda: len(seen) >= 7, 90), f"{len(seen)} turns")
time.sleep(1.5); shot("5-ask")
ok("it waits for the answer", len(seen) == 7)
a, b, c, d = bar(); sh(f"input tap {c - dp(60)} {d - dp(32)}")
ok("it finished", until(lambda: len(seen) >= 8)); time.sleep(1.2); shot("6-done")

got = log(); print(got)
ok("typed Korean and pressed enter", "enter=안녕 abc" in got)
ok("tapped under our own bar", "sent=안녕 abc" in got)
ok("replaced the text", "sent=다시" in got)
ok("no password was typed", "secret focused" in got and not re.search(r"secret=[1-9]", got))
ok("scrolled", re.search(r"top=[1-9]", got)); ok("held", "long" in got)
results = {r["tool_use_id"]: r for m in (seen[-1]["messages"] if seen else []) if m["role"] == "user" for r in m["content"] if r["type"] == "tool_result"}
for r in results.values(): print("   ", r["tool_use_id"], r.get("is_error", False), r["content"][:110])
ok("password refused, and the step after it", "password" in results["t3_3"]["content"] and results["t3_4"].get("is_error"))
ok("outside refused", "outside" in results["t4_4"]["content"]); ok("unknown app says which there are", "표적" in results["t5_1"]["content"])
ok("the yes arrived", "said yes" in results["t6_1"]["content"])
def bare(m): return [{k: v for k, v in b.items() if k != "cache_control"} for b in m["content"]]
ok("history only grows", all(bare(x) == bare(y) for s, t in zip(seen, seen[1:]) for x, y in zip(s["messages"], t["messages"])))
ok("at most four cache marks", all(json.dumps(s).count("cache_control") <= 4 for s in seen))
ok("every turn has a picture", all(s["messages"][-1]["content"][-1]["type"] == "image" for s in seen))
json.dump([{**s, "messages": json.loads(re.sub(r'"data": "[^"]{99,}"', '"data": "..."', json.dumps(s["messages"])))} for s in seen[-1:]], open(f"out/{name}-request.json", "w"), ensure_ascii=False, indent=1)
import base64
for i, s in enumerate(seen): open(f"out/{name}-claude{i}.jpg", "wb").write(base64.b64decode(s["messages"][-1]["content"][-1]["source"]["data"]))

time.sleep(9); ok("folds again", bar()[2] - bar()[0] < dp(80))
request("777"); time.sleep(4); shot("7-busy")
a, b, c, d = bar(); sh(f"input tap {c - dp(40)} {(b + d) // 2}")
ok("stop breaks the call off", broken.wait(10)); time.sleep(1); shot("8-stopped")
sh("settings put secure enabled_accessibility_services null"); time.sleep(1)
sh("am start -n app.mydive/.Main"); time.sleep(2)
def off():
    for n in nodes():
        if "화면 비우기" in (n.get("text") or ""): return n
for _ in range(6):
    if off() is not None: break
    w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]); sh(f"input swipe {w // 2} {int(h * .7)} {w // 2} {int(h * .3)} 300"); time.sleep(1)
ok("the switch is there", off() is not None)
press(lambda n: "화면 비우기" in (n.get("text") or "")); sh("input keyevent 3")
sh("settings put secure enabled_accessibility_services app.mydive/app.mydive.Pilot"); time.sleep(4)
shown = [b for b in re.split(r"\n  Window #\d+ ", sh("dumpsys window windows"))[1:] if "mydive" in b and re.search(r"ty=(ACCESSIBILITY_OVERLAY|2032)\b", b) and "mViewVisibility=0x0" in b]
ok("nothing of ours is on the screen", not shown, str(len(shown))); shot("9-clean")
ok("nothing crashed", "app.mydive" not in adb("logcat", "-d", "-b", "crash"), adb("logcat", "-d", "-b", "crash")[-3000:])
sys.exit(bool(bad))

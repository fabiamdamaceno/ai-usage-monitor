#!/usr/bin/python3 -I
"""Faz o papel de codex, agy e claude no laboratório. Ajustes em ~/.fake/<cli>.<nome>; veja tests/lab/README.md."""
import datetime as dt
import json
import os
import sys
import time

me = os.path.basename(sys.argv[0])
fake = os.path.join(os.environ["HOME"], ".fake")


def setting(name, default):
    try:
        return open(f"{fake}/{me}.{name}").read().strip()
    except OSError:
        return default


mode = setting("mode", "ok")
used5, used7 = float(setting("used5", "40")), float(setting("used7", "30"))
now = int(time.time())
reset5 = now + int(setting("left5min", "120")) * 60
reset7 = now + int(setting("left7h", "90")) * 3600


def codex():
    if "app-server" not in sys.argv:
        print("codex simulado:", *sys.argv[1:])
        return
    limits = {
        "limitId": "codex",
        "planType": "plus",
        "primary": {"usedPercent": used5, "windowDurationMins": 300, "resetsAt": reset5},
        "secondary": {"usedPercent": used7, "windowDurationMins": 10080, "resetsAt": reset7},
    }
    signed_out = mode == "logout"
    for line in sys.stdin:
        msg = json.loads(line)
        if msg.get("id") is None:
            continue
        reply = {"id": msg["id"], "result": {}}
        if msg["method"] == "account/read":
            account = None if signed_out else {"type": "chatgpt", "planType": "plus"}
            reply["result"] = {"account": account, "requiresOpenaiAuth": True}
        elif msg["method"] == "account/rateLimits/read":
            if signed_out:
                reply = {"id": msg["id"], "error": {"code": -32600, "message": "authentication required to read rate limits"}}
            else:
                reply["result"] = {"rateLimits": limits}
        print(json.dumps(reply), flush=True)


def agy():
    if mode == "logout":
        sys.exit("Not signed in. Please sign in.")

    def bucket(name, window, used, reset):
        data = {"id": name, "window": window, "remaining_fraction": round(1 - used / 100, 4)}
        if used > 0:
            data["reset_time"] = dt.datetime.fromtimestamp(reset, dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        return data

    buckets = [bucket("gemini-weekly", "weekly", used7, reset7), bucket("gemini-5h", "5h", used5, reset5)]
    groups = [{"name": "Gemini Models", "buckets": buckets}]
    print(json.dumps({"status": "SUCCESS", "command": {"name": "usage", "data": {"groups": groups}}}))


def claude():
    if mode == "logout":
        print(json.dumps({"type": "result", "is_error": True, "result": "Not logged in · Please run /login"}))
        sys.exit(1)

    def when(ts):
        text = dt.datetime.fromtimestamp(ts, dt.timezone.utc).strftime("%b %-d, %-I:%M%p")
        return text[:-2] + text[-2:].lower()

    text = (
        f"Current session: {used5:.0f}% used · resets {when(reset5)} (UTC)\n"
        f"Current week (all models): {used7:.0f}% used · resets {when(reset7)} (UTC)"
    )
    print(json.dumps({"type": "result", "subtype": "success", "is_error": False, "result": text}))


if "--version" in sys.argv:
    print(me, "1.0 (simulada)")
elif mode == "broken":
    print("unexpected output v9")
elif mode == "crash":
    sys.exit("internal failure")
else:
    time.sleep(60 if mode == "slow" else float(setting("delay", "0")))
    {"codex": codex, "agy": agy, "claude": claude}[me]()

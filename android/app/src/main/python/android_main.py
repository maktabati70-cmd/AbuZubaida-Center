# -*- coding: utf-8 -*-
"""
مشغّل مركز أبو زبيدة داخل تطبيق أندرويد.
ملفات البرنامج (rased.py و sources_default.py و ui/) مدمجة في الحزمة rasedapp داخل التطبيق،
وتُنسخ عند أول تشغيل (أو عند تثبيت إصدار أحدث من التطبيق) إلى مجلد بيانات التطبيق،
ومن هناك تعمل وتتحدث تلقائياً من GitHub مثل نسخة الحاسوب.
"""
import os
import re
import sys
import json
import time
import pkgutil
import threading
import traceback

STATE = {"started": False, "error": "", "stage": "", "home": ""}
FALLBACK_FILES = ["rased.py", "sources_default.py", "ui/index.html", "ui/style.css", "ui/app.js",
                  "ui/icon-192.png", "ui/icon-512.png"]


def _version(data):
    m = re.search(rb'^VERSION\s*=\s*"([^"]+)"', data or b"", re.M)
    return m.group(1).decode() if m else ""


def _bundled(path):
    try:
        return pkgutil.get_data("rasedapp", path)
    except Exception:
        return None


def _install_files(home):
    """ينسخ الملفات المدمجة إلى مجلد البيانات إن لم توجد، أو إن كانت المدمجة أحدث (بعد تحديث التطبيق)."""
    bundled_main = _bundled("rased.py")
    if not bundled_main:
        raise RuntimeError("ملفات البرنامج غير مدمجة في التطبيق")
    cur = os.path.join(home, "rased.py")
    installed = open(cur, "rb").read() if os.path.exists(cur) else b""
    files = FALLBACK_FILES
    try:
        listed = json.loads(_bundled("files.json") or b"{}").get("files") or []
        files = [f for f in listed if f.startswith("ui/") or (f.endswith(".py") and "/" not in f
                                                             and f not in ("start.py", "build_exe.py"))] or files
    except Exception:
        pass
    fresh = not installed or _version(bundled_main) > _version(installed)
    for f in files:
        dst = os.path.join(home, f)
        if fresh or not os.path.exists(dst):
            data = _bundled(f)
            if data is None:
                continue
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            with open(dst + ".new", "wb") as fh:
                fh.write(data)
            os.replace(dst + ".new", dst)


def _run(home, port):
    try:
        STATE["stage"] = "تجهيز الملفات"
        _install_files(home)
        os.environ["RASED_HOME"] = home
        os.environ["RASED_ANDROID"] = "1"
        os.environ["RASED_PORT"] = str(port)
        if home not in sys.path:
            sys.path.insert(0, home)
        STATE["stage"] = "تشغيل المحرك"
        import rased
        rased.start_services()
        STATE["stage"] = "تشغيل الواجهة"
        STATE["started"] = True
        rased.serve_forever("127.0.0.1")
    except Exception:
        STATE["error"] = traceback.format_exc()[-1500:]
        STATE["stage"] = "خطأ"
        try:
            with open(os.path.join(home, "startup_error.txt"), "w", encoding="utf-8") as fh:
                fh.write(STATE["error"])
        except Exception:
            pass


def start(home, port=5050):
    """يُستدعى من خدمة التطبيق. يعمل في الخلفية ويعود فوراً."""
    if STATE["home"]:
        return "running"
    STATE["home"] = home
    os.makedirs(home, exist_ok=True)
    threading.Thread(target=_run, args=(home, int(port)), daemon=True).start()
    return "starting"


def status():
    return json.dumps({"stage": STATE["stage"], "error": STATE["error"], "started": STATE["started"]}, ensure_ascii=False)

#!/usr/bin/env python3
"""Capture 360x800 design frames from index.html using headless Chrome."""

from __future__ import annotations

import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))
HTML = f"file://{ROOT}/index.html"
OUT = os.path.join(ROOT, "frames")
SCREENS = [
    "foundations",
    "list-empty",
    "list-notes",
    "list-search",
    "drawer",
    "editor-empty",
    "editor-filled",
    "dialog-tags",
    "dialog-delete",
    "list-notes-dark",
    "editor-filled-dark",
]


def main() -> int:
    os.makedirs(OUT, exist_ok=True)
    chrome = os.environ.get("CHROME_BIN", "google-chrome")
    for screen in SCREENS:
        dest = os.path.join(OUT, f"{screen}.png")
        cmd = [
            chrome,
            "--headless=new",
            "--no-sandbox",
            "--disable-gpu",
            "--disable-dev-shm-usage",
            f"--user-data-dir=/tmp/memo-m3-{screen}",
            "--hide-scrollbars",
            "--window-size=360,800",
            "--virtual-time-budget=4000",
            f"--screenshot={dest}",
            f"{HTML}?screen={screen}",
        ]
        try:
            subprocess.run(cmd, timeout=15, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except subprocess.TimeoutExpired:
            pass
        if not os.path.exists(dest) or os.path.getsize(dest) < 1000:
            print(f"failed {screen}", file=sys.stderr)
            return 1
        print(f"captured {screen}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

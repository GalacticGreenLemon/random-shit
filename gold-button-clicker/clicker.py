"""
Gold button auto-clicker.

Looks at your screen, finds the gold "hand" button (button.png) and clicks it
whenever it shows up.

  F6   start / pause
  F8   quit
  Slam the mouse into the top-left corner of the screen to emergency-stop.

Run:  python clicker.py            (or double-click run.bat on Windows)
Options:  python clicker.py --help
"""

import argparse
import ctypes
import os
import sys
import threading
import time

import cv2
import mss
import numpy as np
import pyautogui
from pynput import keyboard

HERE = os.path.dirname(os.path.abspath(__file__))

# Make screenshot pixels and mouse pixels agree on Windows with display scaling.
if sys.platform == "win32":
    try:
        ctypes.windll.shcore.SetProcessDpiAwareness(2)
    except Exception:
        try:
            ctypes.windll.user32.SetProcessDPIAware()
        except Exception:
            pass

pyautogui.FAILSAFE = True  # mouse to top-left corner = stop
pyautogui.PAUSE = 0


def load_template(path):
    tpl = cv2.imread(path, cv2.IMREAD_COLOR)
    if tpl is None:
        sys.exit(f"Could not read template image: {path}")
    return tpl


def find_button(screen_bgr, template, scales, threshold):
    """Return (x, y, score, scale) of the best match above threshold, or None."""
    best = None
    sh, sw = screen_bgr.shape[:2]
    for s in scales:
        tpl = cv2.resize(template, None, fx=s, fy=s,
                         interpolation=cv2.INTER_AREA if s < 1 else cv2.INTER_LINEAR)
        th, tw = tpl.shape[:2]
        if th > sh or tw > sw or th < 12:
            continue
        res = cv2.matchTemplate(screen_bgr, tpl, cv2.TM_CCOEFF_NORMED)
        _, score, _, loc = cv2.minMaxLoc(res)
        if best is None or score > best[2]:
            best = (loc[0] + tw // 2, loc[1] + th // 2, score, s)
    if best and best[2] >= threshold:
        return best
    return None


def click_at(x, y):
    # Roblox often ignores a click unless the mouse actually moved first.
    pyautogui.moveTo(x, y)
    pyautogui.moveRel(1, 0)
    pyautogui.moveRel(-1, 0)
    pyautogui.mouseDown()
    time.sleep(0.03)
    pyautogui.mouseUp()


def main():
    ap = argparse.ArgumentParser(description="Auto-click the gold hand button.")
    ap.add_argument("--image", default=os.path.join(HERE, "button.png"),
                    help="picture of the button to look for (default: button.png)")
    ap.add_argument("--threshold", type=float, default=0.70,
                    help="how sure it must be before clicking, 0-1 (default 0.70)")
    ap.add_argument("--interval", type=float, default=0.15,
                    help="seconds between screen checks (default 0.15)")
    ap.add_argument("--cooldown", type=float, default=0.25,
                    help="seconds to wait after a click (default 0.25)")
    ap.add_argument("--monitor", type=int, default=1,
                    help="which monitor to watch, 1 = main (default 1)")
    ap.add_argument("--start", action="store_true",
                    help="start clicking right away instead of waiting for F6")
    args = ap.parse_args()

    template = load_template(args.image)
    all_scales = [round(0.4 + 0.05 * i, 2) for i in range(25)]  # 0.4x .. 1.6x
    locked_scales = None  # once found, only search near that size (faster)

    running = threading.Event()
    quitting = threading.Event()
    if args.start:
        running.set()

    def on_press(key):
        if key == keyboard.Key.f6:
            if running.is_set():
                running.clear()
                print("[paused]  press F6 to resume")
            else:
                running.set()
                print("[running] press F6 to pause, F8 to quit")
        elif key == keyboard.Key.f8:
            quitting.set()
            return False

    keyboard.Listener(on_press=on_press, daemon=True).start()

    print("Gold button clicker ready.")
    print("  F6 = start/pause   F8 = quit   mouse to top-left corner = emergency stop")
    if not running.is_set():
        print("[paused]  press F6 to start")

    clicks = 0
    with mss.mss() as sct:
        mon = sct.monitors[args.monitor]
        while not quitting.is_set():
            if not running.is_set():
                time.sleep(0.05)
                continue

            shot = np.array(sct.grab(mon))[:, :, :3]  # BGRA -> BGR
            scales = locked_scales or all_scales
            hit = find_button(shot, template, scales, args.threshold)

            if hit:
                x, y, score, s = hit
                if locked_scales is None:
                    locked_scales = [round(s + d, 2) for d in (-0.05, 0, 0.05)]
                    print(f"  found button at size {s:.2f}x, locking to that size")
                try:
                    click_at(mon["left"] + x, mon["top"] + y)
                except pyautogui.FailSafeException:
                    print("Emergency stop (mouse in corner). Bye.")
                    return
                clicks += 1
                print(f"  click #{clicks} at ({x}, {y})  match {score:.2f}")
                time.sleep(args.cooldown)
            else:
                time.sleep(args.interval)

    print(f"Quit. {clicks} clicks total.")


if __name__ == "__main__":
    try:
        main()
    except pyautogui.FailSafeException:
        print("Emergency stop (mouse in corner). Bye.")

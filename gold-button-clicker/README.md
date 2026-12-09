# Gold button clicker

Watches your screen for the gold "hand" button and clicks it whenever it shows up.
It runs outside Roblox: it only looks at the screen and moves your mouse, like a person would.

## Setup (Windows)

1. Install Python from https://www.python.org/downloads/ and tick **"Add python.exe to PATH"** in the installer.
2. Download this `gold-button-clicker` folder.
3. Double-click **`run.bat`**. The first time, it installs what it needs.

## Use

- Open Roblox. The button has to be visible on your **main monitor**.
- **F6**: start or pause
- **F8**: quit
- **Emergency stop**: move the mouse into the top-left corner of the screen.

While it's running it takes over your mouse each time the button appears, so pause it (F6) when you want to use your mouse.

## If it doesn't click

- **It never finds the button**: take a screenshot, crop just the gold circle with the hand
  (like `button.png`), save it over `button.png`, then try again.
  You can also lower the confidence: `py clicker.py --threshold 0.6`
- **It finds the button but the click does nothing**: run `run.bat` as administrator.
- **It clicks the wrong thing**: raise the confidence: `py clicker.py --threshold 0.8`

Other options: `py clicker.py --help`

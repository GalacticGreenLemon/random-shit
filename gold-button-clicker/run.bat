@echo off
cd /d "%~dp0"
echo Installing / checking requirements...
py -m pip install -q -r requirements.txt || python -m pip install -q -r requirements.txt
py clicker.py %* || python clicker.py %*
pause

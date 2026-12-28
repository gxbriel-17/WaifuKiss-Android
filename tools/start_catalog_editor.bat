@echo off
cd /d "%~dp0.."
python tools\run_catalog_order_editor.py
if errorlevel 1 pause

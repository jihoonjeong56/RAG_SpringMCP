@echo off
chcp 65001 > nul
title Ollama Server

set "OLLAMA_DIR=G:\Portable_AI_Studio\Engine\ollama"
set "OLLAMA_MODELS=G:\Portable_AI_Studio\Engine\models"
set "PATH=%OLLAMA_DIR%;%PATH%"

if not exist "%OLLAMA_DIR%\ollama.exe" (
    echo [ERROR] Cannot find %OLLAMA_DIR%\ollama.exe
    pause
    exit /b
)

tasklist /FI "IMAGENAME eq ollama.exe" 2>NUL | find /I "ollama.exe" > NUL
if "%ERRORLEVEL%"=="0" (
    echo [INFO] Ollama is already running.
    echo If models are missing, end ollama.exe in Task Manager and run this file again.
    echo.
    ollama list
    pause
    exit /b
)

echo [INFO] Models path: %OLLAMA_MODELS%
echo [INFO] Starting Ollama server. Keep this window open.
echo.
ollama serve
pause

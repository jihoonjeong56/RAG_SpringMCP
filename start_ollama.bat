@echo off
chcp 65001 > nul
title Ollama Server

rem 이 파일이 있는 폴더의 상위 폴더(드라이브 문자와 무관) 기준으로 경로를 계산.
for %%I in ("%~dp0..") do set "ROOT=%%~fI"

set "OLLAMA_DIR=%ROOT%\Portable_AI_Studio\Engine\ollama"
set "OLLAMA_MODELS=%ROOT%\Portable_AI_Studio\Engine\models"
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

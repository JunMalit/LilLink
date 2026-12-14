@echo off
setlocal

rem ==========================================================================
rem  Lil Link Host - build script
rem
rem  Builds a standalone "Lil Link Host.exe" with PyInstaller. The result needs
rem  no Python installation on the PC where it runs.
rem
rem  Run from a terminal inside the windows-host folder:
rem      .\build.bat            (PowerShell)
rem      build.bat              (Command Prompt)
rem
rem  Requires the project virtual environment (.venv) with the development
rem  packages installed:  pip install -r requirements-dev.txt
rem  Output: dist\Lil Link Host.exe
rem  Also created (safe to delete): build\ folder and "Lil Link Host.spec"
rem ==========================================================================

rem Work from the folder this script lives in, whatever the current directory.
cd /d "%~dp0"

set "APP_NAME=Lil Link Host"
set "VENV_PYTHON=%CD%\.venv\Scripts\python.exe"

if not exist "%VENV_PYTHON%" goto :no_venv

"%VENV_PYTHON%" -m PyInstaller --version >nul 2>&1
if errorlevel 1 goto :no_pyinstaller

echo.
echo Building "%APP_NAME%.exe" - this usually takes 1 to 3 minutes...
echo.

"%VENV_PYTHON%" -m PyInstaller ^
    --noconfirm ^
    --clean ^
    --onefile ^
    --console ^
    --name "%APP_NAME%" ^
    --collect-submodules websockets ^
    main.py
if errorlevel 1 goto :build_failed

if not exist "dist\%APP_NAME%.exe" goto :build_failed

echo.
echo Smoke test: starting the built program with --version...
"dist\%APP_NAME%.exe" --version
if errorlevel 1 goto :smoke_failed

echo.
echo ==========================================================================
echo  BUILD SUCCEEDED
echo  Program: %CD%\dist\%APP_NAME%.exe
echo  To test it:  ^& ".\dist\%APP_NAME%.exe" --dry-run
echo ==========================================================================
exit /b 0

:no_venv
echo.
echo ERROR: the virtual environment was not found at:
echo     %VENV_PYTHON%
echo Create it first, from this folder:
echo     py -3.12 -m venv .venv
echo     .\.venv\Scripts\Activate.ps1
echo     pip install -r requirements-dev.txt
exit /b 1

:no_pyinstaller
echo.
echo ERROR: PyInstaller is not installed in the virtual environment.
echo Install it with:
echo     .\.venv\Scripts\Activate.ps1
echo     pip install -r requirements-dev.txt
exit /b 1

:build_failed
echo.
echo ERROR: the build failed. Scroll up for the first error message.
echo If it mentions a missing module, send me that text together with the
echo warnings file in:  build\%APP_NAME%\
exit /b 1

:smoke_failed
echo.
echo ERROR: the program was built but failed to start. Send me the text above.
echo Warnings from the build are in:  build\%APP_NAME%\
exit /b 1
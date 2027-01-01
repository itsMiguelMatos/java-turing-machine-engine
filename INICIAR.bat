@echo off
setlocal
cd /d "%~dp0"
set "MODE=gui"
if /i "%~1"=="menu" set "MODE=menu"
set "JAVA=java"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
if exist "%~dp0runtime\bin\java.exe" set "JAVA=%~dp0runtime\bin\java.exe"
if not exist "%~dp0engine.jar" (
    if not exist "%~dp0target\engine.jar" (
        if not exist "%~dp0scripts\build.ps1" (
            echo engine.jar not found. Extract the entire ZIP before starting.
            pause
            exit /b 1
        )
        call "%~dp0COMPILAR.bat"
        if errorlevel 1 exit /b 1
    )
)
set "JAR=%~dp0engine.jar"
if not exist "%JAR%" set "JAR=%~dp0target\engine.jar"
"%JAVA%" -jar "%JAR%" %MODE%
set "result=%errorlevel%"
if not "%result%"=="0" (
    echo Unable to start. Use the portable release or install Java 21.
    pause
)
exit /b %result%

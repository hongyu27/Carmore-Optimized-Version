@echo off
setlocal
chcp 65001 >nul
pushd "%~dp0"
set "RUNJAVA=java.exe"
if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "RUNJAVA=%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "RUNJAVA=%JAVA_HOME%\bin\java.exe"
"%RUNJAVA%" -version >nul 2>&1
if errorlevel 1 (
  echo 电脑上没有找到 Java。请在装有 Java 或 Android Studio 的电脑上运行。
) else (
  "%RUNJAVA%" -Dfile.encoding=UTF-8 -cp tools SignCarMore
)
popd
pause

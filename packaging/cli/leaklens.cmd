@echo off
rem Starts the LEAKLENS command line. Needs Java 21.
setlocal DisableDelayedExpansion
rem Windows looks for programs in the current folder first. A scanned project could contain its own
rem "java.exe", so that is switched off.
set "NoDefaultCurrentDirectoryInExePath=1"
if defined JAVA_HOME (set "LEAKLENS_JAVA=%JAVA_HOME%\bin\java.exe") else (set "LEAKLENS_JAVA=java.exe")
if defined JAVA_HOME if not exist "%LEAKLENS_JAVA%" goto missing
if not defined JAVA_HOME (where /q $PATH:java.exe || goto missing)
rem If Java itself crashed, its report could contain text from a scanned file.
"%LEAKLENS_JAVA%" -XX:+SuppressFatalErrorMessage -cp "%~dp0lib\*" com.leaklens.cli.LeakLensCli %*
exit /b %ERRORLEVEL%
:missing
echo leaklens: Java was not found. Install Java 21, or set JAVA_HOME to its folder. 1>&2
exit /b 3

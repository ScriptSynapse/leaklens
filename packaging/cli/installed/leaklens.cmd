@echo off
rem Starts the command line of the installed LEAKLENS, which has its own Java.
"%~dp0..\leaklens-cli.exe" %*
exit /b %ERRORLEVEL%

@echo off
rem Roda os testes dos plugins da Mesa com a bancada oficial do XMage (ver LEIA-ME.md).
rem   testar.cmd            todos os testes
rem   testar.cmd Gigante    so as classes ou metodos com esse texto no nome
java "%~dp0Testar.java" %*
exit /b %errorlevel%

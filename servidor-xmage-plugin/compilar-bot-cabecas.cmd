@echo off
rem Compila o bot do Two-Headed Giant (MesaCabecasBot.java) e gera mage-player-ai-mesacabecas-1.4.63.jar.
rem Ele estende o bot da Mesa, que nao muda: usa o mage-player-ai-mesa-1.4.63.jar pronto, e os dois vao juntos em mage-server\plugins\.
rem Precisa de um JDK no PATH e do XMage 1.4.63 (pasta ..\..\XMage ao lado do repositorio, ou a variavel MESA_XMAGE).
rem No config.xml do servidor, DEPOIS da linha "Computer - mad" (a ponte poe sozinha no XMage deste PC; no Zera e a mao):
rem   ^<playerType name="Computer - monte carlo" jar="mage-player-ai-mesacabecas-1.4.63.jar" className="mage.player.ai.MesaCabecasBot"/^>
cd /d "%~dp0"
if "%MESA_XMAGE%"=="" set MESA_XMAGE=%~dp0..\..\XMage
set SRV=%MESA_XMAGE%\xmage\mage-server
if not exist "%SRV%\lib" echo Nao achei o XMage em %MESA_XMAGE%. Diga onde esta na variavel MESA_XMAGE.& exit /b 2
if exist botcab-classes rmdir /s /q botcab-classes
mkdir botcab-classes
javac --release 8 -proc:none -nowarn -encoding UTF-8 -cp "mage-player-ai-mesa-1.4.63.jar;%SRV%\lib\*;%SRV%\plugins\*" -d botcab-classes src\mage\player\ai\MesaCabecasBot.java || exit /b 1
jar cf mage-player-ai-mesacabecas-1.4.63.jar -C botcab-classes . || exit /b 1
rmdir /s /q botcab-classes
echo Pronto: mage-player-ai-mesacabecas-1.4.63.jar

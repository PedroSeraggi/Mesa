@echo off
rem Compila o Two-Headed Giant novo (MesaCabecas*.java) e gera mage-game-mesagigante-1.4.63.jar.
rem Precisa de um JDK no PATH e do XMage 1.4.63 (pasta ..\..\XMage ao lado do repositorio, ou a variavel MESA_XMAGE).
rem O jar usa a MesaGiganteMatch, que esta no mage-game-mesachefe-1.4.63.jar: os dois vao juntos em mage-server\plugins\.
rem No config.xml do servidor precisa da linha do tipo de jogo (a ponte poe sozinha no XMage deste PC; no Zera e a mao):
rem   ^<gameType name="Commander Two-Headed Mesa" jar="mage-game-mesagigante-1.4.63.jar" className="mage.game.MesaCabecasMatch" typeName="mage.game.MesaCabecasType"/^>
cd /d "%~dp0"
if "%MESA_XMAGE%"=="" set MESA_XMAGE=%~dp0..\..\XMage
set SRV=%MESA_XMAGE%\xmage\mage-server
if not exist "%SRV%\lib" echo Nao achei o XMage em %MESA_XMAGE%. Diga onde esta na variavel MESA_XMAGE.& exit /b 2
if exist cabecas-classes rmdir /s /q cabecas-classes
mkdir cabecas-classes
javac --release 8 -proc:none -nowarn -encoding UTF-8 -sourcepath src -cp "%SRV%\lib\*;%SRV%\plugins\*" -d cabecas-classes src\mage\game\MesaCabecas*.java || exit /b 1
pushd cabecas-classes\mage\game && (for %%f in (*.class) do @echo %%f| findstr /b MesaCabecas >nul || del "%%f") & popd
jar cf mage-game-mesagigante-1.4.63.jar -C cabecas-classes . || exit /b 1
rmdir /s /q cabecas-classes
echo Pronto: mage-game-mesagigante-1.4.63.jar

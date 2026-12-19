@echo off
rem Abre o Two-Headed Giant de teste neste PC: um servidor copiado e 2 Mesas (ou 4: jogar-teste.cmd 4). Ver LEIA-ME.md.
cd /d "%~dp0"
java JogarTeste.java %*

@echo off
setlocal
title Vela para Samsung - Prueba local
echo Usa esta prueba solo en la red de confianza de tu casa.
echo El PC y la TV deben estar en la misma red.
echo Si Windows bloquea la conexion, no desactives el firewall.
echo El programa no cambia el firewall ni el router.
echo.
choice /C SN /N /M "Compartir la demo en la red de casa durante 30 minutos? [S/N] "
if errorlevel 2 exit /b 0
if not "%errorlevel%"=="1" exit /b 0
echo.
echo En la TV, abre Internet y escribe la direccion completa de la siguiente linea.
echo Mantener esta ventana abierta mientras se usa la prueba.
echo.
py -3.12 -V >nul 2>&1
if errorlevel 1 (
    python -I -B "%~dp0preview.py" --lan
) else (
    py -3.12 -I -B "%~dp0preview.py" --lan
)
if errorlevel 1 echo Comprueba que tienes Python 3.12 y la carpeta de la prueba completa.
pause

@echo off
setlocal
cd /d "%~dp0"
title Grabadora de llamadas - Instalacion
echo ==================================================
echo   Grabadora de llamadas - instalacion por USB
echo ==================================================
echo.

where adb >nul 2>nul && (set "ADB=adb" & goto :adb_ok)
if exist "%~dp0platform-tools\adb.exe" goto :adb_local
echo Descargando las herramientas de Android (adb), unos 7 MB...
curl -L -s -o "%TEMP%\platform-tools.zip" https://dl.google.com/android/repository/platform-tools-latest-windows.zip
if errorlevel 1 goto :error_adb
tar -xf "%TEMP%\platform-tools.zip" -C "%~dp0"
if errorlevel 1 goto :error_adb
:adb_local
set "ADB=%~dp0platform-tools\adb.exe"
:adb_ok
"%ADB%" start-server >nul 2>nul

echo.
echo 1) En el telefono activa la "Depuracion USB":
echo      Ajustes ^> Acerca del telefono ^> Version del software: pulsalo 7 veces.
echo      Luego Ajustes ^> Mas ajustes ^> Opciones de desarrollador ^> Depuracion USB.
echo 2) Conecta el cable USB y, en el telefono, pulsa "Permitir" en el aviso
echo    "Permitir depuracion USB" (marca "Permitir siempre desde este ordenador").
echo.
echo Esperando al telefono...
"%ADB%" wait-for-device
for /f "delims=" %%m in ('"%ADB%" shell getprop ro.product.model') do set "MODEL=%%m"
echo Telefono detectado: %MODEL%
echo.

echo Instalando la app (si el telefono pide confirmar la instalacion, aceptala)...
"%ADB%" install -r -g "%~dp0GrabadoraLlamadas.apk"
if errorlevel 1 (
  echo.
  echo No se pudo instalar. En Vivo activa tambien:
  echo   Opciones de desarrollador ^> "Instalar a traves de USB"
  echo y vuelve a ejecutar este archivo.
  goto :fin
)

echo.
choice /c SN /m "Quieres desactivar la accesibilidad de Cube ACR para que no compitan por el microfono"
if errorlevel 2 (set "CUBE=0") else (set "CUBE=1")

echo.
echo Configurando el telefono...
"%ADB%" push "%~dp0configurar-telefono.sh" /data/local/tmp/gl-config.sh >nul
"%ADB%" shell DISABLE_CUBE=%CUBE% sh /data/local/tmp/gl-config.sh

echo.
echo ==================================================
echo  Listo. Solo queda hacer en el telefono:
echo   1. En la app: Configuracion inicial ^> "Descargar modelo de espanol".
echo   2. Ajustes ^> Bateria ^> Consumo en segundo plano ^> Grabadora de llamadas
echo      ^> "Permitir consumo alto".
echo   3. En la vista de apps recientes, bloquea la app con el candado.
echo ==================================================
goto :fin

:error_adb
echo No se pudo descargar adb. Descarga "SDK Platform-Tools for Windows" de
echo https://developer.android.com/tools/releases/platform-tools
echo y descomprime la carpeta platform-tools junto a este archivo.

:fin
echo.
pause

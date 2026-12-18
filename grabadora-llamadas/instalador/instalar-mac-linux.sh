#!/bin/sh
# Grabadora de llamadas - instalación por USB (macOS / Linux)
cd "$(dirname "$0")" || exit 1
if command -v adb >/dev/null 2>&1; then ADB=adb
else
  case "$(uname)" in Darwin) OS=darwin ;; *) OS=linux ;; esac
  if [ ! -x platform-tools/adb ]; then
    echo "Descargando adb..."
    curl -L -s -o /tmp/pt.zip "https://dl.google.com/android/repository/platform-tools-latest-$OS.zip" && unzip -q -o /tmp/pt.zip -d . || { echo "No se pudo descargar adb"; exit 1; }
  fi
  ADB=./platform-tools/adb
fi
echo "Activa la Depuración USB en el teléfono, conéctalo y pulsa «Permitir»."
echo "Esperando al teléfono..."
$ADB wait-for-device
echo "Teléfono: $($ADB shell getprop ro.product.model)"
$ADB install -r -g GrabadoraLlamadas.apk || { echo "No se pudo instalar (en Vivo activa «Instalar a través de USB»)."; exit 1; }
printf "¿Desactivar la accesibilidad de Cube ACR? [S/n] "; read r
case "$r" in n|N) CUBE=0 ;; *) CUBE=1 ;; esac
$ADB push configurar-telefono.sh /data/local/tmp/gl-config.sh >/dev/null
$ADB shell DISABLE_CUBE=$CUBE sh /data/local/tmp/gl-config.sh
echo
echo "Listo. En el teléfono: descarga el modelo de español desde la app,"
echo "pon «Permitir consumo alto» en Batería y bloquea la app en recientes."

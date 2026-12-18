#!/system/bin/sh
# Se ejecuta DENTRO del teléfono (adb shell). Configura la Grabadora de llamadas.
PKG=es.grabadora.llamadas
SVC=$PKG/$PKG.CallRecorderService
CUBE=com.catalinagroup.callrecorder

echo "- Permitiendo ajustes restringidos (Android 15)"
appops set $PKG ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null

echo "- Concediendo permisos"
for p in RECORD_AUDIO READ_PHONE_STATE READ_CALL_LOG READ_CONTACTS POST_NOTIFICATIONS; do
  if pm grant $PKG android.permission.$p 2>/dev/null; then echo "    OK  $p"; else echo "    FALLO  $p (concedelo desde la app)"; fi
done

echo "- Quitando restricciones de bateria"
dumpsys deviceidle whitelist +$PKG >/dev/null 2>&1
cmd appops set $PKG RUN_IN_BACKGROUND allow 2>/dev/null
cmd appops set $PKG RUN_ANY_IN_BACKGROUND allow 2>/dev/null

echo "- Activando el servicio de accesibilidad"
cur=$(settings get secure enabled_accessibility_services)
[ "$cur" = "null" ] && cur=""
if [ "$DISABLE_CUBE" = "1" ]; then
  echo "    Desactivando la accesibilidad de Cube ACR"
  cur=$(echo "$cur" | tr ':' '\n' | grep -v "^$CUBE/" | tr '\n' ':' | sed 's/^:*//;s/:*$//')
fi
case ":$cur:" in
  *":$SVC:"*|*":$PKG/.CallRecorderService:"*) ;;
  *) if [ -n "$cur" ]; then cur="$cur:$SVC"; else cur="$SVC"; fi ;;
esac
settings put secure enabled_accessibility_services "$cur"
settings put secure accessibility_enabled 1

echo
echo "Comprobacion:"
settings get secure enabled_accessibility_services | tr ':' '\n' | grep -q "^$PKG/" \
  && echo "    OK  Servicio de accesibilidad activo" \
  || echo "    FALLO  Activalo a mano en Ajustes > Accesibilidad"
dumpsys deviceidle whitelist | grep -q $PKG \
  && echo "    OK  Sin optimizacion de bateria" \
  || echo "    FALLO  Quita la optimizacion de bateria desde la app"

am start -n $PKG/.MainActivity >/dev/null 2>&1
rm -f /data/local/tmp/gl-config.sh

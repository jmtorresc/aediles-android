#!/bin/bash
# Construye la aplicación Android y deja el resultado en dist/.
#
# Uso: build-aux/build-apk.sh [debug|qa|release] [--aab] [--check] [--install] [--offline]
#   debug      (por defecto) APK de depuración, con el servidor de desarrollo propuesto
#   qa         la de publicación (R8) firmada con la clave de depuración, para probarla en el
#              emulador contra el servidor de desarrollo; no se distribuye
#   release    la de publicación. Se firma si está AEDILES_KEYSTORE (docs/publicacion.md); las
#              contraseñas que falten se piden sin mostrarlas. Sin clave, sale sin firmar.
#   --aab      además el AAB para Google Play (solo con release)
#   --check    antes, lint y pruebas
#   --install  instala el APK en el dispositivo o emulador conectado (adb)
#   --offline  Gradle sin red (con las dependencias ya descargadas)
#
# Deja dist/aediles-VERSIÓN-VARIANTE.apk (y .aab y el mapping.txt de R8 con release).
set -euo pipefail

variant=debug
aab=false
check=false
install=false
gradle_args=()
for arg in "$@"; do
  case "$arg" in
    debug|qa|release) variant="$arg" ;;
    --aab) aab=true ;;
    --check) check=true ;;
    --install) install=true ;;
    --offline) gradle_args+=(--offline) ;;
    -h|--help) sed -n '2,18p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "opción desconocida: $arg (ver --help)" >&2; exit 2 ;;
  esac
done
step() { printf '\n== %s\n' "$*"; }
fail() { echo "error: $*" >&2; exit 1; }

$aab && [ "$variant" != release ] && fail "--aab solo tiene sentido con release"
# La ruta del almacén de claves, absoluta antes de cambiar de carpeta
if [ -n "${AEDILES_KEYSTORE:-}" ]; then
  AEDILES_KEYSTORE="$(realpath "$AEDILES_KEYSTORE")"
  [ -f "$AEDILES_KEYSTORE" ] || fail "no existe el almacén de claves $AEDILES_KEYSTORE"
  export AEDILES_KEYSTORE
fi
cd "$(dirname "$0")/.."

step "Herramientas"
command -v java >/dev/null || fail "falta el JDK 21 o posterior"
java_major="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.specification.version = //p')"
[ "${java_major:-0}" -ge 21 ] || fail "hace falta el JDK 21 o posterior (hay el $java_major)"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[ -z "$sdk" ] && [ -f local.properties ] && sdk="$(sed -n 's/^sdk\.dir=//p' local.properties)"
[ -n "$sdk" ] && [ -d "$sdk" ] || fail "no encuentro el SDK de Android: define ANDROID_HOME o sdk.dir en local.properties"
echo "JDK $java_major · SDK en $sdk"
version="$(sed -n 's/^ *versionName = "\(.*\)"$/\1/p' app/build.gradle.kts)"
[ -n "$version" ] || fail "no encuentro versionName en app/build.gradle.kts"

signed=false
if [ "$variant" = release ]; then
  step "Firma"
  if [ -n "${AEDILES_KEYSTORE:-}" ]; then
    export AEDILES_KEY_ALIAS="${AEDILES_KEY_ALIAS:-aediles}"
    if [ -z "${AEDILES_KEYSTORE_PASSWORD:-}" ]; then
      [ -t 0 ] || fail "falta AEDILES_KEYSTORE_PASSWORD"
      read -rsp "Contraseña del almacén de claves: " AEDILES_KEYSTORE_PASSWORD; echo
      export AEDILES_KEYSTORE_PASSWORD
    fi
    signed=true
    # Sin la caché de configuración de Gradle: así las contraseñas no se guardan en disco
    gradle_args+=(--no-configuration-cache)
    echo "con $AEDILES_KEYSTORE (alias $AEDILES_KEY_ALIAS)"
  else
    echo "sin AEDILES_KEYSTORE: el APK y el AAB saldrán sin firmar"
  fi
fi

if $check; then
  step "Licencias de terceros"
  python3 build-aux/licenses.py --check || fail "el inventario de licencias de terceros no está al día"
fi

cap="${variant^}"
tasks=()
$check && tasks+=(lint testDebugUnitTest)
tasks+=("assemble$cap")
$aab && tasks+=(bundleRelease)
step "Gradle: ${tasks[*]}"
./gradlew "${gradle_args[@]}" "${tasks[@]}"

step "Resultado"
mkdir -p dist
out="app/build/outputs/apk/$variant"
apk="$(find "$out" -maxdepth 1 -name '*.apk' | head -1)"
[ -n "$apk" ] || fail "Gradle no ha dejado ningún APK en $out"
suffix=""
[ "$variant" = release ] && ! $signed && suffix="-sin-firmar"
dest="dist/aediles-$version-$variant$suffix.apk"
cp "$apk" "$dest"
files=("$dest")
if [ "$variant" = release ]; then
  cp app/build/outputs/mapping/release/mapping.txt "dist/aediles-$version-mapping.txt"
  files+=("dist/aediles-$version-mapping.txt")
  if $aab; then
    cp app/build/outputs/bundle/release/app-release.aab "dist/aediles-$version$suffix.aab"
    files+=("dist/aediles-$version$suffix.aab")
  fi
fi
for f in "${files[@]}"; do
  printf '%s (%s)\n' "$PWD/$f" "$(du -h "$f" | cut -f1)"
done

# Firma comprobada con apksigner (de las build-tools más recientes)
apksigner="$(find "$sdk/build-tools" -maxdepth 2 -name apksigner 2>/dev/null | sort -V | tail -1)"
if [ -n "$apksigner" ] && { [ "$variant" != release ] || $signed; }; then
  "$apksigner" verify --print-certs "$dest" 2>/dev/null | grep -E 'certificate (DN|SHA-256)' | sed 's/^Signer #1 //'
fi

if $install; then
  step "Instalación"
  adb="$sdk/platform-tools/adb"
  [ -x "$adb" ] || adb=adb
  "$adb" install -r "$dest"
fi

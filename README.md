# Aediles para Android

Aplicación nativa de Aediles: Kotlin, Jetpack Compose y Material 3 (color dinámico, borde a borde, navegación adaptable a tableta). Sigue las [guías de Material Design 3](https://m3.material.io/) (ver docs/diseno.md) y trabaja **sin conexión**: guarda una copia de los tableros y una cola de cambios pendientes que se envía al volver la red.

Aediles es un gestor de tareas en tableros, para una persona o un equipo. Tiene tres aplicaciones, las tres software libre: [Android](https://github.com/jmtorresc/aediles-android), [GNOME y Windows](https://github.com/jmtorresc/aediles-desktop) y [web](https://github.com/jmtorresc/aediles-web). Todas se conectan a un servidor de Aediles, cuyo código no es público.

Este es uno de los cuatro repositorios de Aediles: el del servidor (API, despliegue y documentación, no público) y uno por aplicación. Para desarrollar, este se clona dentro del repositorio del servidor con el nombre `Android`, junto a `Web` y `Desktop`. Las rutas `docs/…`, `Api/…`, `Web/…` y `Desktop/…` que aparecen en este documento y en los comentarios del código se refieren a esa disposición: `docs/` y `Api/` son del servidor, y las otras dos, de las demás aplicaciones. Los cambios de esta aplicación se confirman, se etiquetan (`android-vX.Y.Z`) y se suben aquí.

## Organización

| Carpeta (`app/src/main/java/com/jamonete/aediles/`) | Contenido |
|---|---|
| `core/` | sin dependencias de Android y con sus pruebas: modelo, réplica y cola de operaciones (`Replica.kt`, igual que la del escritorio), planificador (`Planner.kt`), campos personalizados (`Fields.kt`), índices fraccionarios |
| `data/` | Room (`Database.kt`), API con OkHttp (`Api.kt`), OAuth con AppAuth (`Auth.kt`), sesión cifrada con el Keystore (`SecureStore.kt`), tiempo real de Reverb (`Realtime.kt`), la sesión que une réplica y red (`Session.kt`), sincronización en segundo plano (`SyncWorker.kt`) y notificaciones (`Notifier.kt`) |
| `ui/` | interfaz en Compose: inicio de sesión, tableros, tablero (una lista por página en el móvil y columnas en la tableta, según las clases de ancho de `common/Adaptive.kt`), hoja o panel lateral de tarjeta (con campos personalizados, plantillas, copias y espejos), bandeja, planificador, búsqueda, avisos, importación desde Trello, automatizaciones, ajustes y moderación (la puerta de los términos de uso en `terms/`, y denunciar y bloquear en `moderation/`: docs/moderacion.md) |
| `AppGraph.kt` | dependencias de la aplicación, sin marco de inyección: estado de la sesión y ciclo de vida del proceso |
| `build-aux/strings.py` | **fuente de los textos** en inglés y español: genera `res/values*/strings.xml` (no se editan a mano) |

La lógica de sincronización es la de la web y el escritorio (docs/sincronizacion.md): cada acción se aplica al momento en la réplica, se encola y se envía por `/sync/ops`; los cambios de los demás llegan por el canal privado del usuario en Reverb mientras la aplicación está en primer plano y por `/sync`; mientras una entidad tiene cambios propios pendientes, los del servidor se aplazan. En segundo plano, WorkManager sincroniza cada 30 minutos y en cuanto vuelve la red si quedan cambios sin enviar, y muestra los avisos nuevos como notificaciones.

## Desarrollo

Hace falta el JDK 21 o posterior, el SDK de Android con la plataforma 37 (`compileSdk` 37.2) y la API en marcha (`docker compose up -d` en el repositorio del servidor). En `local.properties` va la ruta del SDK (`sdk.dir=…`), que no se versiona.

```bash
build-aux/build-apk.sh --install
```

`build-aux/build-apk.sh` comprueba el JDK y el SDK, construye la variante pedida y deja el resultado en `dist/`:
- `debug`, la predeterminada;
- `qa`;
- `release`, firmada si hay clave (las contraseñas que falten se piden sin mostrarlas).

También acepta `--aab` (el AAB para Google Play), `--check` (lint y pruebas antes) e `--install` (lo instala con adb). Con Gradle directamente: `./gradlew installDebug`.

En las compilaciones de depuración la dirección del servidor propuesta es `http://localhost:8000` y se permite HTTP sin cifrar solo hacia `localhost`, `127.0.0.1` y `10.0.2.2` (`src/debug/res/xml/network_security_config.xml`). Con el emulador, se redirigen los puertos de la API y de Reverb al equipo:

```bash
adb reverse tcp:8000 tcp:8000
```

```bash
adb reverse tcp:8080 tcp:8080
```

Para ver la interfaz de tableta en el mismo emulador se le da la pantalla de una Galaxy Tab S8 Ultra (SM-X900; 1480 × 924 dp en apaisado) y, al acabar, se le devuelve la suya:

```bash
adb shell wm size 2960x1848 && adb shell wm density 320
```

```bash
adb shell wm size reset && adb shell wm density reset
```

La aplicación obtiene de `GET /api/v1/config` el cliente OAuth público (`oauth_clients.android`) y la configuración del tiempo real, así que no necesita nada más. El inicio de sesión se abre en una pestaña personalizada del navegador y vuelve a la aplicación por `com.jamonete.aediles:/oauth/callback`.

Los textos se cambian en `build-aux/strings.py` y se regeneran con:

```bash
python3 build-aux/strings.py
```

Antes de integrar un cambio:

```bash
./gradlew lint testDebugUnitTest assembleDebug assembleRelease
```

Las pruebas son de JVM: el núcleo (réplica, planificador, campos, plantillas y espejos, índices, Markdown), el cliente de la API contra MockWebServer (renovación de tokens, subida de importaciones y automatizaciones) y, con Robolectric, la réplica en Room, los textos y el resumen accesible de las tarjetas.

### Licencias de terceros

La aplicación lleva dentro las licencias de las bibliotecas que usa (**Ajustes → Acerca de → Licencias de terceros**), con sus avisos de copyright, como piden. El inventario (`app/src/main/assets/third_party_licenses.json`) no se escribe a mano: `build-aux/licenses.py` lo saca de los módulos de `releaseRuntimeClasspath`, con la licencia de sus POM y los ficheros LICENSE y NOTICE de sus `.jar` y `.aar`, todo de la caché de Gradle (sin red). Los textos estándar están en `build-aux/licenses/`.

```bash
python3 build-aux/licenses.py
```

Gradle comprueba antes de compilar (`verifyThirdPartyLicenses`) que el inventario lista exactamente las dependencias actuales: al añadir o actualizar una hay que regenerarlo. El script falla si aparece una biblioteca sin licencia clara o con una licencia que aún no se ha revisado; `build-aux/build-apk.sh --check` comprueba además, con `licenses.py --check`, que el fichero guardado es el que saldría ahora.

### Dependencias

Las versiones están en `gradle/libs.versions.toml` y Gradle **verifica cada dependencia** con las sumas SHA-256 de `gradle/verification-metadata.xml`: una dependencia nueva o alterada hace fallar la compilación. Al cambiar una versión hay que regenerarlo y revisar la diferencia:

```bash
./gradlew --no-configuration-cache --write-verification-metadata sha256 assembleDebug assembleRelease lintDebug testDebugUnitTest
```

Los metadatos se generan en Linux, como la CI: algunas herramientas del SDK (aapt2) tienen un artefacto por sistema operativo, así que en macOS o Windows hay que regenerarlos para compilar.

## Seguridad

- **Inicio de sesión** con OAuth 2 (Authorization Code + PKCE S256) mediante AppAuth en una pestaña personalizada del navegador: la aplicación nunca ve la contraseña. La redirección usa el esquema propio de la aplicación, protegido por PKCE y por el `state` (cuando haya dominio, se cambiará por un App Link verificado).
- **Tokens** cifrados con AES-GCM y una clave del Android Keystore que no sale del dispositivo. Se renuevan de uno en uno porque el servidor rota el *refresh token* y revoca la sesión si ve uno reutilizado. Nunca aparecen en los registros (`toString` los oculta).
- **Datos locales** en el almacenamiento privado de la aplicación, fuera de las copias de seguridad y de la transferencia entre dispositivos (`allowBackup="false"` y `dataExtractionRules`). Al cerrar sesión se borran primero la réplica y la cola, y después se revoca la sesión en el servidor; también se purgan los tableros a los que se pierde el acceso.
- **Red**: sin tráfico en claro en la versión publicada (`cleartextTrafficPermitted="false"`), certificados del sistema y sin seguir redirecciones. Los adjuntos se abren en el navegador con la URL firmada y temporal que da el servidor.
- **Contenido**: el Markdown se convierte a texto de Compose sin WebView ni HTML, con enlaces solo `http`, `https` y `mailto`.
- **Notificaciones** privadas: en la pantalla de bloqueo solo aparece «Nuevo aviso en Aediles», sin nombres ni texto.
- **Componentes exportados** solo los imprescindibles: la actividad principal (lanzador, «Compartir» y accesos directos), la de AppAuth que recibe la redirección y, de AndroidX, los receptores de diagnóstico de WorkManager y de perfiles (protegidos con el permiso de sistema `DUMP`) y el servicio de trabajos (solo para el sistema, con `BIND_JOB_SERVICE`). El receptor de «Marcar como leído» no se exporta.
- **Publicación** con R8 (código reducido y ofuscado) y recursos reducidos. La clave de firma no está en el repositorio: se toma de variables de entorno (`AEDILES_KEYSTORE`…) y, sin ellas, el APK y el AAB salen sin firmar.

## Publicar una versión

1. Escribe las novedades en `build-aux/strings.py` como `release_notes_X_Y_Z` (inglés y español) y añade la versión, con su fecha, al principio de `RELEASES` en `ui/settings/ReleaseNotes.kt`. **Ajustes → Novedades** muestra el historial completo, como la sección Novedades de la aplicación de GNOME. Para Google Play, una versión corta (500 caracteres como mucho) en `fastlane/metadata/android/<idioma>/changelogs/<versionCode>.txt`.
2. Sube `versionCode` y `versionName` en `app/build.gradle.kts`.
3. `python3 build-aux/strings.py` y las comprobaciones de arriba.
4. Prueba la versión reducida con R8 en el emulador contra el servidor de desarrollo: la variante `qa` es la de publicación firmada con la clave de depuración.

```bash
./gradlew assembleQa
```

```bash
adb install -r app/build/outputs/apk/qa/app-qa.apk
```

5. Compila firmado, con la clave de publicación fuera del repositorio. Las variables y el resto de pasos (Play Console, `mapping.txt`, ficha de la tienda en `fastlane/`) están en docs/publicacion.md:

```bash
AEDILES_KEYSTORE=~/claves/aediles-publicacion.jks build-aux/build-apk.sh release --aab --check
```

6. Commit, etiqueta y subida, en este repositorio:

```bash
git tag -a android-vX.Y.Z -m "Aediles para Android X.Y.Z"
git push origin main android-vX.Y.Z
```

## Licencia

© 2026 Jaime Torres. Software libre bajo la [GPL-3.0-or-later](LICENSE): puedes usarlo, estudiarlo, modificarlo y redistribuirlo en los términos de esa licencia, sin ninguna garantía.

Las bibliotecas que usa y sus licencias están en la propia aplicación (**Ajustes → Licencias de terceros**) y en [`app/src/main/assets/third_party_licenses.json`](app/src/main/assets/third_party_licenses.json).

El nombre «Aediles» y su logotipo no se pueden usar en versiones modificadas.

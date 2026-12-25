#!/usr/bin/env python3
"""Genera el inventario de licencias de terceros que la aplicación lleva dentro
(app/src/main/assets/third_party_licenses.json; Ajustes → Acerca de → Licencias de terceros).

Sale de lo que de verdad va en el paquete de publicación: los módulos de `releaseRuntimeClasspath`
(con los transitivos), que lista la tarea `:app:thirdPartyModules`. De cada uno se toma, de la caché
de Gradle del equipo (sin red): la licencia que declara su POM (o el de su padre) y los ficheros
LICENSE y NOTICE que trae su .jar o .aar. Los artefactos de un mismo proyecto se agrupan, y los
textos idénticos se guardan una sola vez.

  python3 build-aux/licenses.py           regenera el inventario
  python3 build-aux/licenses.py --check   falla si el guardado no es el que saldría ahora

Además, `./gradlew` comprueba antes de compilar (`verifyThirdPartyLicenses`) que el inventario
lista exactamente los módulos actuales. El script falla si un módulo no tiene licencia clara o
si es una que aún no se ha revisado: entonces hay que mirarla y añadirla aquí.
"""
import glob
import hashlib
import io
import json
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUTPUT = ROOT / 'app' / 'src' / 'main' / 'assets' / 'third_party_licenses.json'
MODULES = ROOT / 'app' / 'build' / 'third-party' / 'modules.txt'
STANDARD = ROOT / 'build-aux' / 'licenses'
CACHE = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle')) / 'caches' / 'modules-2' / 'files-2.1'

# Licencias revisadas, por cómo las nombran los POM (nombre o dirección). Todas son permisivas:
# piden conservar el aviso de copyright y el texto, que es lo que hace este inventario. Una
# licencia nueva (copyleft, no comercial…) hace fallar el script hasta que alguien la mire.
SPDX = [
    (r'apache.*2|apache\.org/licenses/LICENSE-2\.0', 'Apache-2.0'),
    (r'BSD-3-Clause|BSD 3-Clause', 'BSD-3-Clause'),
    (r'BSD-2-Clause|BSD 2-Clause', 'BSD-2-Clause'),
    (r'\bMIT\b', 'MIT'),
]

# Título de cada licencia para la pantalla
TITLES = {
    'Apache-2.0': 'Apache License 2.0',
    'BSD-3-Clause': 'BSD 3-Clause License',
    'BSD-2-Clause': 'BSD 2-Clause License',
    'MIT': 'MIT License',
}

# Licencias que obligan a decir dónde está el código fuente de la biblioteca (hoy, ninguna)
SOURCE_REQUIRED = ('MPL-2.0', 'LGPL-2.1-only', 'LGPL-2.1-or-later', 'LGPL-3.0-only', 'LGPL-3.0-or-later')

# Proyectos: (patrón de `grupo:artefacto`, nombre, página). El primero que coincide manda; lo que
# no coincide con ninguno sale solo, con el nombre y la página de su POM.
PROJECTS = [
    (r'androidx\.datastore:datastore-preferences-external-protobuf$', 'Protocol Buffers (en AndroidX DataStore)', 'https://github.com/protocolbuffers/protobuf'),
    (r'androidx\.compose[.:]', 'Jetpack Compose', 'https://developer.android.com/jetpack/compose'),
    (r'androidx\.', 'AndroidX (Jetpack)', 'https://developer.android.com/jetpack/androidx'),
    (r'org\.jetbrains\.(compose|androidx)\.', 'Compose Multiplatform', 'https://github.com/JetBrains/compose-multiplatform'),
    (r'org\.jetbrains\.kotlin:', 'Kotlin', 'https://kotlinlang.org/'),
    (r'org\.jetbrains\.kotlinx:kotlinx-coroutines', 'kotlinx.coroutines', 'https://github.com/Kotlin/kotlinx.coroutines'),
    (r'org\.jetbrains\.kotlinx:kotlinx-serialization', 'kotlinx.serialization', 'https://github.com/Kotlin/kotlinx.serialization'),
    (r'org\.jetbrains\.kotlinx:atomicfu', 'kotlinx.atomicfu', 'https://github.com/Kotlin/kotlinx-atomicfu'),
    (r'org\.jetbrains:annotations$', 'JetBrains Annotations', 'https://github.com/JetBrains/java-annotations'),
    (r'com\.squareup\.okhttp3:', 'OkHttp', 'https://square.github.io/okhttp/'),
    (r'com\.squareup\.okio:', 'Okio', 'https://square.github.io/okio/'),
    (r'io\.coil-kt\.coil3:', 'Coil', 'https://coil-kt.github.io/coil/'),
    (r'org\.commonmark:', 'commonmark-java', 'https://github.com/commonmark/commonmark-java'),
    (r'net\.openid:appauth$', 'AppAuth for Android', 'https://github.com/openid/AppAuth-Android'),
    (r'com\.google\.accompanist:', 'Accompanist', 'https://github.com/google/accompanist'),
    (r'com\.google\.guava:listenablefuture$', 'Guava ListenableFuture', 'https://github.com/google/guava'),
    (r'org\.jspecify:', 'JSpecify', 'https://jspecify.dev/'),
]

# Avisos de copyright que el fichero de licencia del artefacto no trae y la licencia pide conservar
COPYRIGHT = {
    # AndroidX reempaqueta protobuf-javalite con el texto BSD sin la línea de copyright del original
    'Protocol Buffers (en AndroidX DataStore)': 'Copyright 2008 Google Inc. All rights reserved.',
}


def fail(message: str) -> None:
    sys.exit(f'licenses.py: {message}')


def cached(group: str, artifact: str, version: str, suffixes: tuple[str, ...]) -> list[Path]:
    """Ficheros de un módulo en la caché de Gradle (cada uno está en una carpeta con su suma)."""
    found = [Path(p) for p in glob.glob(str(CACHE / group / artifact / version / '*' / '*'))]
    return sorted(p for p in found if p.name.endswith(suffixes) and not p.name.endswith(('-sources.jar', '-javadoc.jar')))


def pom(group: str, artifact: str, version: str) -> ET.Element | None:
    files = cached(group, artifact, version, ('.pom',))
    if not files:
        return None
    root = ET.parse(files[0]).getroot()
    # Sin el espacio de nombres, para buscar por nombre de etiqueta
    for element in root.iter():
        element.tag = element.tag.rsplit('}', 1)[-1]
    return root


def declared(group: str, artifact: str, version: str) -> tuple[list[str], str, str, str]:
    """Licencias (SPDX), nombre, página y empaquetado que declara el POM; las licencias, si faltan, las de su padre."""
    root = pom(group, artifact, version)
    if root is None:
        fail(f'falta el POM de {group}:{artifact}:{version} en la caché de Gradle ({CACHE})')
    name = (root.findtext('name') or artifact).strip()
    packaging = (root.findtext('packaging') or 'jar').strip()
    url = (root.findtext('url') or root.findtext('scm/url') or '').strip()
    node = root
    for _ in range(5):
        licenses = [(e.findtext('name') or '', e.findtext('url') or '') for e in node.findall('licenses/license')]
        if licenses:
            return [spdx(n, u, f'{group}:{artifact}:{version}') for n, u in licenses], name, url, packaging
        parent = node.find('parent')
        if parent is None:
            break
        node = pom(parent.findtext('groupId'), parent.findtext('artifactId'), parent.findtext('version'))
        if node is None:
            break
    return [], name, url, packaging


def spdx(name: str, url: str, module: str) -> str:
    for pattern, identifier in SPDX:
        if re.search(pattern, name, re.I) or re.search(pattern, url, re.I):
            return identifier
    fail(f'{module} declara una licencia sin revisar: «{name}» ({url}). Mírala y añádela a SPDX.')


def normalized(text: str) -> str:
    return ' '.join(text.split())


def bundled(path: Path) -> list[tuple[str, str]]:
    """Ficheros LICENSE, NOTICE y COPYING de un .jar o .aar (y del classes.jar de dentro): (clase, texto)."""
    found = []

    def scan(archive: zipfile.ZipFile) -> None:
        for entry in sorted(archive.namelist()):
            base = entry.rsplit('/', 1)[-1].upper()
            if entry == 'classes.jar':
                scan(zipfile.ZipFile(io.BytesIO(archive.read(entry))))
            elif re.match(r'(LICEN[SC]E|NOTICE|COPYING)([._-].*)?$', base) and not entry.endswith('/'):
                kind = 'NOTICE' if base.startswith('NOTICE') else 'LICENSE'
                found.append((kind, archive.read(entry).decode('utf-8', errors='replace').replace('\r\n', '\n').strip() + '\n'))

    with zipfile.ZipFile(path) as archive:
        scan(archive)
    return found


def project(group: str, artifact: str) -> tuple[str, str] | None:
    for pattern, name, url in PROJECTS:
        if re.match(pattern, f'{group}:{artifact}'):
            return name, url
    return None


def build() -> str:
    modules = [line.split(':') for line in MODULES.read_text().split()]
    standard = {path.stem: path.read_text(encoding='utf-8').strip() + '\n' for path in sorted(STANDARD.glob('*.txt'))}
    standard_normalized = {identifier: normalized(text) for identifier, text in standard.items()}
    texts: dict[str, dict[str, str]] = {}
    libraries: dict[tuple[str, str], dict] = {}

    def keep(title: str, text: str) -> str:
        """Guarda un texto una sola vez; devuelve su clave. El estándar de una licencia va con su identificador."""
        flat = normalized(text)
        for identifier, reference in standard_normalized.items():
            # Hay quien lo trae sin el apéndice final («How to apply…»): es el mismo texto
            if flat == reference or (len(flat) > 2000 and reference.startswith(flat)):
                texts.setdefault(identifier, {'title': TITLES[identifier], 'text': standard[identifier]})
                return identifier
        key = hashlib.sha256(flat.encode()).hexdigest()[:12]
        texts.setdefault(key, {'title': title, 'text': text})
        return key

    boms = []
    for group, artifact, version in modules:
        module = f'{group}:{artifact}:{version}'
        licenses, pom_name, pom_url, packaging = declared(group, artifact, version)
        archives = cached(group, artifact, version, ('.jar', '.aar'))
        files = [item for path in archives for item in bundled(path)]
        if not licenses and packaging == 'pom' and not archives:
            # Una lista de versiones (BOM): no lleva código ni licencia propia. Se apunta con su proyecto
            boms.append((group, artifact, module))
            continue
        if not licenses:
            fail(f'{module} no declara licencia, ni su POM padre. Mírala y añade el caso.')
        license_id = ' AND '.join(dict.fromkeys(licenses))
        name, url = project(group, artifact) or (pom_name, pom_url)
        library = libraries.setdefault((name, license_id), {
            'name': name, 'license': license_id, 'url': url, 'artifacts': [], 'texts': [], 'versions': set(), 'own': False,
        })
        library['artifacts'].append(module)
        library['versions'].add(version)
        for kind, text in files:
            title = 'NOTICE' if kind == 'NOTICE' else TITLES.get(license_id, license_id)
            key = keep(title, text)
            library['own'] = library['own'] or kind == 'LICENSE'
            if key not in library['texts']:
                library['texts'].append(key)
        if any(identifier in SOURCE_REQUIRED for identifier in licenses):
            library['source'] = pom_url or url

    for group, artifact, module in boms:
        name = (project(group, artifact) or (None, None))[0]
        owners = [library for (owner, _), library in libraries.items() if owner == name]
        if len(owners) != 1:
            fail(f'{module} es una lista de versiones (BOM) sin proyecto claro al que apuntarla.')
        owners[0]['artifacts'].append(module)

    result = []
    for library in sorted(libraries.values(), key=lambda item: item['name'].lower()):
        identifiers = library['license'].split(' AND ')
        if not library.pop('own'):
            # Sin fichero propio: el texto estándar. Vale para Apache-2.0 (no lleva aviso dentro);
            # una BSD o una MIT sin su aviso de copyright no se puede cumplir así
            for identifier in identifiers:
                if identifier != 'Apache-2.0' or identifier not in standard:
                    fail(f'{library["name"]} ({identifier}) no trae su fichero de licencia: hay que añadir su texto con su copyright.')
                library['texts'].insert(0, keep(TITLES[identifier], standard[identifier]))
        # La licencia primero y los NOTICE después
        library['texts'].sort(key=lambda key: texts[key]['title'] == 'NOTICE')
        if library['name'] in COPYRIGHT:
            library['copyright'] = COPYRIGHT[library['name']]
        versions = library.pop('versions')
        if len(versions) == 1:
            library['version'] = next(iter(versions))
        library['artifacts'].sort()
        result.append(library)
    used = {key for library in result for key in library['texts']}
    document = {'libraries': result, 'texts': {key: texts[key] for key in sorted(used)}}
    return json.dumps(document, ensure_ascii=False, indent=1) + '\n'


def main() -> None:
    check = '--check' in sys.argv[1:]
    listing = subprocess.run(['./gradlew', '--offline', '-q', ':app:thirdPartyModules'], cwd=ROOT)
    if listing.returncode != 0:
        fail('no se han podido listar las dependencias (./gradlew :app:thirdPartyModules)')
    document = build()
    data = json.loads(document)
    if check:
        if not OUTPUT.exists() or OUTPUT.read_text(encoding='utf-8') != document:
            fail('el inventario guardado no está al día: ejecuta `python3 build-aux/licenses.py`')
    else:
        OUTPUT.parent.mkdir(parents=True, exist_ok=True)
        OUTPUT.write_text(document, encoding='utf-8')
    count = sum(len(library['artifacts']) for library in data['libraries'])
    licenses = sorted({library['license'] for library in data['libraries']})
    print(f'{len(data["libraries"])} bibliotecas ({count} artefactos), {len(data["texts"])} textos; licencias: {", ".join(licenses)}')


if __name__ == '__main__':
    main()

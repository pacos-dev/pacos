#!/usr/bin/env python3
"""Exercise the published parent against generated plugin archives locally."""
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile
import xml.etree.ElementTree as ET

# Maven XML namespace is an identifier, not a network request.
MAVEN_POM_NAMESPACE = 'http://maven.apache.org/POM/4.0.0'  # NOSONAR
COMMONS_LANG_GAV = 'org.apache.commons:commons-lang3:3.17.0'
COMMONS_TEXT_GAV = 'org.apache.commons:commons-text:1.13.1'
DEPENDENCY_CLOSE = '</dependency>'
DEPENDENCIES_OPEN = '<dependencies>'
DEPENDENCIES_CLOSE = '</dependencies>'

LIBRARIES_KEY = 'libraries'

root = Path(__file__).resolve().parent
project = root / 'basic'
pom = project / 'pom.xml'
original = pom.read_text()
jar = project / 'target/v2-basic-1.0.jar'

def build(phase='package'):
    subprocess.run(['mvn', '-q', '-f', str(pom), phase], check=True)
    with zipfile.ZipFile(jar) as archive:
        names = archive.namelist()
        descriptor = json.loads(archive.read('META-INF/pacos/plugin-classpath.json'))
        catalogs = [root.parent.parent / 'pacos-config/target/classes/META-INF/pacos' / name
                    for name in ('shared-contracts-v1.txt', 'platform-isolated-artifacts-v1.txt')]
        platform_ids = {line for catalog in catalogs for line in catalog.read_text().splitlines()[1:]}
        assert not platform_ids.intersection(':'.join(library['gav'].split(':')[:2])
                                            for library in descriptor[LIBRARIES_KEY])
        for library in descriptor[LIBRARIES_KEY]:
            data = archive.read(library['path'])
            assert hashlib.sha256(data).hexdigest() == library['sha256']
            local = Path.home() / '.m2/repository' / Path(library['gav'].split(':')[0].replace('.', '/')) / library['gav'].split(':')[1] / library['gav'].split(':')[2] / ('-'.join(library['gav'].split(':')[1:]) + '.jar')
            assert data == local.read_bytes()
        assert 'example/Plugin.class' in names
        assert not any(name.endswith('junit.jar') for name in names)
        assert not any(name.endswith('pacos-base-3.8.0.jar') for name in names)
        return descriptor

try:
    first = build()
    assert [library['gav'] for library in first[LIBRARIES_KEY]] == [COMMONS_LANG_GAV]
    assert first == build()
    prefix = original.split(DEPENDENCIES_OPEN)[0]
    suffix = '</project>'
    def scenario(dependencies, management=''):
        pom.write_text(prefix + management + DEPENDENCIES_OPEN + dependencies + DEPENDENCIES_CLOSE + suffix)
        return [entry['gav'] for entry in build()[LIBRARIES_KEY]]
    text = '<dependency><groupId>org.apache.commons</groupId><artifactId>commons-text</artifactId><version>1.13.1</version></dependency>'
    lang = '<dependency><groupId>org.apache.commons</groupId><artifactId>commons-lang3</artifactId><version>3.17.0</version></dependency>'
    effective = project / 'target/effective-fixture-pom.xml'
    subprocess.run(['mvn', '-q', '-f', str(pom), 'help:effective-pom', '-Doutput=' + str(effective.resolve())], check=True)
    ns = {'m': MAVEN_POM_NAMESPACE}
    managed_lang = next(dep.findtext('m:version', namespaces=ns) for dep in ET.parse(effective).findall('m:dependencyManagement/m:dependencies/m:dependency', ns)
                        if dep.findtext('m:groupId', namespaces=ns) == 'org.apache.commons' and dep.findtext('m:artifactId', namespaces=ns) == 'commons-lang3')
    assert scenario(text) == ['org.apache.commons:commons-lang3:' + managed_lang, COMMONS_TEXT_GAV]
    assert scenario(text + lang) == [COMMONS_LANG_GAV, COMMONS_TEXT_GAV]
    assert scenario(lang.replace('3.17.0', '3.21.0')) == ['org.apache.commons:commons-lang3:3.21.0']
    assert scenario(lang) == [COMMONS_LANG_GAV]
    managed = '<dependencyManagement><dependencies>' + lang + '</dependencies></dependencyManagement>'
    assert scenario(text, managed) == [COMMONS_LANG_GAV, COMMONS_TEXT_GAV]
    excluded = text.replace(DEPENDENCY_CLOSE, '<exclusions><exclusion><groupId>org.apache.commons</groupId><artifactId>commons-lang3</artifactId></exclusion></exclusions></dependency>')
    assert scenario(excluded) == [COMMONS_TEXT_GAV]
    assert scenario(lang.replace(DEPENDENCY_CLOSE, '<optional>true</optional></dependency>')) == [COMMONS_LANG_GAV]
    provider = root / 'optional-provider/pom.xml'
    subprocess.run(['mvn', '-q', '-f', str(provider), 'install'], check=True)
    provider_dependency = '<dependency><groupId>example</groupId><artifactId>optional-provider</artifactId><version>1.0</version></dependency>'
    assert scenario(provider_dependency) == ['example:optional-provider:1.0']
    assert scenario(provider_dependency + lang) == ['example:optional-provider:1.0', COMMONS_LANG_GAV]
    shared_provider = root / 'shared-provider/pom.xml'
    subprocess.run(['mvn', '-q', '-f', str(shared_provider), 'install'], check=True)
    shared_dependency = '<dependency><groupId>example</groupId><artifactId>shared-provider</artifactId><version>1.0</version></dependency>'
    assert scenario(shared_dependency) == ['example:shared-provider:1.0']
    shared_descriptor = build()
    assert set(shared_descriptor) == {'formatVersion', LIBRARIES_KEY}
    assert all(not library['gav'].startswith('org.pacos:pacos-base:') for library in shared_descriptor[LIBRARIES_KEY])
    assert scenario(lang.replace(DEPENDENCY_CLOSE, '<scope>runtime</scope></dependency>')) == [COMMONS_LANG_GAV]
    assert scenario(lang.replace(DEPENDENCY_CLOSE, '<scope>test</scope></dependency>')) == []
    dev = '<dependency><groupId>com.vaadin</groupId><artifactId>vaadin-dev</artifactId><scope>provided</scope><optional>true</optional></dependency>'
    assert scenario(dev) == []
    assert scenario(dev + lang) == [COMMONS_LANG_GAV]
    pom.write_text(prefix + DEPENDENCIES_OPEN + dev.replace('provided', 'compile') + DEPENDENCIES_CLOSE + suffix)
    failure = subprocess.run(['mvn', '-q', '-f', str(pom), 'package'], capture_output=True, text=True)
    assert failure.returncode != 0 and 'Development dependency must use provided scope' in failure.stdout + failure.stderr
    provided = lang.replace(DEPENDENCY_CLOSE, '<scope>provided</scope></dependency>')
    pom.write_text(prefix + DEPENDENCIES_OPEN + provided + DEPENDENCIES_CLOSE + suffix)
    failure = subprocess.run(['mvn', '-q', '-f', str(pom), 'package'], capture_output=True, text=True)
    assert failure.returncode != 0 and 'Provided dependency is not a host contract' in failure.stdout + failure.stderr
    native = '<dependency><groupId>io.netty</groupId><artifactId>netty-codec-native-quic</artifactId><version>4.2.20.Final</version><classifier>linux-x86_64</classifier><scope>runtime</scope></dependency>'
    assert 'io.netty:netty-codec-native-quic:4.2.20.Final:linux-x86_64' in scenario(native)
    classifier = lang.replace(DEPENDENCY_CLOSE, '<classifier>sources</classifier></dependency>')
    pom.write_text(prefix + DEPENDENCIES_OPEN + classifier + DEPENDENCIES_CLOSE + suffix)
    failure = subprocess.run(['mvn', '-q', '-f', str(pom), 'package'], capture_output=True, text=True)
    assert failure.returncode != 0 and 'Unsupported classified dependency' in failure.stdout + failure.stderr
    pom.write_text(original)
    pom.write_text(original.replace('<dependencies><dependency><groupId>org.apache.commons</groupId><artifactId>commons-lang3</artifactId><version>3.17.0</version></dependency></dependencies>', ''))
    empty = build()
    assert empty[LIBRARIES_KEY] == []
    assert set(empty) == {'formatVersion', LIBRARIES_KEY}
    pom.write_text(original)
    assert build() == first
    build('install')
    service_project = root / 'service-library/pom.xml'
    runtime_project = root / 'runtime/pom.xml'
    subprocess.run(['mvn', '-q', '-f', str(service_project), 'install'], check=True)
    subprocess.run(['mvn', '-q', '-f', str(runtime_project), 'package'], check=True)
    original_library = (root / 'service-library/target/service-library-1.0.jar').read_bytes()
    runtime_jar = root / 'runtime/target/generated-1.0.jar'
    with zipfile.ZipFile(runtime_jar) as archive:
        descriptor = json.loads(archive.read('META-INF/pacos/plugin-classpath.json'))
        library = next(entry for entry in descriptor[LIBRARIES_KEY] if entry['gav'] == 'example:service-library:1.0')
        assert archive.read(library['path']) == original_library
        assert hashlib.sha256(original_library).hexdigest() == library['sha256']
    with zipfile.ZipFile(root / 'service-library/target/service-library-1.0.jar') as archive:
        assert b'Multi-Release: true' in archive.read('META-INF/MANIFEST.MF')
        assert archive.read('META-INF/services/example.service.PrivateService').strip() == b'example.service.PrivateProvider'
        assert 'META-INF/versions/21/example/service/MultiReleaseProbe.class' in archive.namelist()
finally:
    pom.write_text(original)

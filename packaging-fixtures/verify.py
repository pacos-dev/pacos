#!/usr/bin/env python3
"""Exercise the published parent against generated plugin archives locally."""
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile

root = Path(__file__).parent
project = root / 'basic'
pom = project / 'pom.xml'
original = pom.read_text()
jar = project / 'target/v2-basic-1.0.jar'

def build(phase='package'):
    subprocess.run(['mvn', '-q', '-f', str(pom), '-Pisolated-plugin-package', phase], check=True)
    with zipfile.ZipFile(jar) as archive:
        names = archive.namelist()
        descriptor = json.loads(archive.read('META-INF/pacos/plugin-classpath.json'))
        catalogs = [root.parent / 'pacos-config/src/main/resources/META-INF/pacos' / name
                    for name in ('shared-contracts-v1.txt', 'platform-isolated-artifacts-v1.txt')]
        platform_ids = {line for catalog in catalogs for line in catalog.read_text().splitlines()[1:]}
        assert not platform_ids.intersection(':'.join(library['gav'].split(':')[:2])
                                            for library in descriptor['libraries'])
        for library in descriptor['libraries']:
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
    assert [library['gav'] for library in first['libraries']] == ['org.apache.commons:commons-lang3:3.17.0']
    assert first == build()
    prefix = original.split('<dependencies>')[0]
    suffix = '</project>'
    def scenario(dependencies, management=''):
        pom.write_text(prefix + management + '<dependencies>' + dependencies + '</dependencies>' + suffix)
        return [entry['gav'] for entry in build()['libraries']]
    text = '<dependency><groupId>org.apache.commons</groupId><artifactId>commons-text</artifactId><version>1.13.1</version></dependency>'
    lang = '<dependency><groupId>org.apache.commons</groupId><artifactId>commons-lang3</artifactId><version>3.17.0</version></dependency>'
    assert scenario(text) == ['org.apache.commons:commons-lang3:3.21.0', 'org.apache.commons:commons-text:1.13.1']
    assert scenario(text + lang) == ['org.apache.commons:commons-lang3:3.17.0', 'org.apache.commons:commons-text:1.13.1']
    assert scenario(lang.replace('3.17.0', '3.21.0')) == ['org.apache.commons:commons-lang3:3.21.0']
    assert scenario(lang) == ['org.apache.commons:commons-lang3:3.17.0']
    managed = '<dependencyManagement><dependencies>' + lang + '</dependencies></dependencyManagement>'
    assert scenario(text, managed) == ['org.apache.commons:commons-lang3:3.17.0', 'org.apache.commons:commons-text:1.13.1']
    excluded = text.replace('</dependency>', '<exclusions><exclusion><groupId>org.apache.commons</groupId><artifactId>commons-lang3</artifactId></exclusion></exclusions></dependency>')
    assert scenario(excluded) == ['org.apache.commons:commons-text:1.13.1']
    assert scenario(lang.replace('</dependency>', '<optional>true</optional></dependency>')) == ['org.apache.commons:commons-lang3:3.17.0']
    provider = root / 'optional-provider/pom.xml'
    subprocess.run(['mvn', '-q', '-f', str(provider), 'install'], check=True)
    provider_dependency = '<dependency><groupId>example</groupId><artifactId>optional-provider</artifactId><version>1.0</version></dependency>'
    assert scenario(provider_dependency) == ['example:optional-provider:1.0']
    assert scenario(provider_dependency + lang) == ['example:optional-provider:1.0', 'org.apache.commons:commons-lang3:3.17.0']
    shared_provider = root / 'shared-provider/pom.xml'
    subprocess.run(['mvn', '-q', '-f', str(shared_provider), 'install'], check=True)
    shared_dependency = '<dependency><groupId>example</groupId><artifactId>shared-provider</artifactId><version>1.0</version></dependency>'
    assert scenario(shared_dependency) == ['example:shared-provider:1.0']
    shared_descriptor = build()
    assert set(shared_descriptor) == {'formatVersion', 'libraries'}
    assert all(not library['gav'].startswith('org.pacos:pacos-base:') for library in shared_descriptor['libraries'])
    assert scenario(lang.replace('</dependency>', '<scope>runtime</scope></dependency>')) == ['org.apache.commons:commons-lang3:3.17.0']
    assert scenario(lang.replace('</dependency>', '<scope>test</scope></dependency>')) == []
    dev = '<dependency><groupId>com.vaadin</groupId><artifactId>vaadin-dev</artifactId><scope>provided</scope><optional>true</optional></dependency>'
    assert scenario(dev) == []
    assert scenario(dev + lang) == ['org.apache.commons:commons-lang3:3.17.0']
    pom.write_text(prefix + '<dependencies>' + dev.replace('provided', 'compile') + '</dependencies>' + suffix)
    failure = subprocess.run(['mvn', '-q', '-f', str(pom), '-Pisolated-plugin-package', 'package'], capture_output=True, text=True)
    assert failure.returncode != 0 and 'Development dependency must use provided scope' in failure.stdout + failure.stderr
    provided = lang.replace('</dependency>', '<scope>provided</scope></dependency>')
    pom.write_text(prefix + '<dependencies>' + provided + '</dependencies>' + suffix)
    failure = subprocess.run(['mvn', '-q', '-f', str(pom), '-Pisolated-plugin-package', 'package'], capture_output=True, text=True)
    assert failure.returncode != 0 and 'Provided dependency is not a host contract' in failure.stdout + failure.stderr
    native = '<dependency><groupId>io.netty</groupId><artifactId>netty-codec-native-quic</artifactId><version>4.2.20.Final</version><classifier>linux-x86_64</classifier><scope>runtime</scope></dependency>'
    assert 'io.netty:netty-codec-native-quic:4.2.20.Final:linux-x86_64' in scenario(native)
    classifier = lang.replace('</dependency>', '<classifier>sources</classifier></dependency>')
    pom.write_text(prefix + '<dependencies>' + classifier + '</dependencies>' + suffix)
    failure = subprocess.run(['mvn', '-q', '-f', str(pom), '-Pisolated-plugin-package', 'package'], capture_output=True, text=True)
    assert failure.returncode != 0 and 'Unsupported classified dependency' in failure.stdout + failure.stderr
    pom.write_text(original)
    pom.write_text(original.replace('<dependencies><dependency><groupId>org.apache.commons</groupId><artifactId>commons-lang3</artifactId><version>3.17.0</version></dependency></dependencies>', ''))
    empty = build()
    assert empty['libraries'] == []
    assert set(empty) == {'formatVersion', 'libraries'}
    pom.write_text(original)
    assert build() == first
    build('install')
    service_project = root / 'service-library/pom.xml'
    runtime_project = root / 'runtime/pom.xml'
    subprocess.run(['mvn', '-q', '-f', str(service_project), 'install'], check=True)
    subprocess.run(['mvn', '-q', '-f', str(runtime_project), '-Pisolated-plugin-package', 'package'], check=True)
    original_library = (root / 'service-library/target/service-library-1.0.jar').read_bytes()
    runtime_jar = root / 'runtime/target/generated-1.0.jar'
    with zipfile.ZipFile(runtime_jar) as archive:
        descriptor = json.loads(archive.read('META-INF/pacos/plugin-classpath.json'))
        library = next(entry for entry in descriptor['libraries'] if entry['gav'] == 'example:service-library:1.0')
        assert archive.read(library['path']) == original_library
        assert hashlib.sha256(original_library).hexdigest() == library['sha256']
    with zipfile.ZipFile(root / 'service-library/target/service-library-1.0.jar') as archive:
        assert b'Multi-Release: true' in archive.read('META-INF/MANIFEST.MF')
        assert archive.read('META-INF/services/example.service.PrivateService').strip() == b'example.service.PrivateProvider'
        assert 'META-INF/versions/21/example/service/MultiReleaseProbe.class' in archive.namelist()
finally:
    pom.write_text(original)

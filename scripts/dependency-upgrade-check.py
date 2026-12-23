#!/usr/bin/env python3
import argparse
import hashlib
import io
import re
import zipfile
from pathlib import Path
import xml.etree.ElementTree as ET

# Maven's XML namespace is an identifier, not a network request.
NS = {'m': 'http://maven.apache.org/POM/4.0.0'}  # NOSONAR


def catalog(directory, name, parts):
    lines = (directory / name).read_text().splitlines()
    if not lines or lines[0] != 'version=1':
        raise ValueError(f'Invalid catalog header: {name}')
    result = {}
    for line in lines[1:]:
        fields = line.split(':')
        key = ':'.join(fields[:2])
        if len(fields) != parts or not all(fields) or any(not re.fullmatch(r'[A-Za-z0-9_.+-]+', field) for field in fields) or key in result:
            raise ValueError(f'Invalid or duplicate coordinate: {line}')
        result[key] = fields[2] if parts == 3 else 'present'
    if not result:
        raise ValueError(f'Empty catalog: {name}')
    return result


def snapshot(directory):
    private = catalog(directory, 'platform-isolated-versions-v1.txt', 3)
    shared = catalog(directory, 'shared-contracts-v1.txt', 2)
    ga = catalog(directory, 'platform-isolated-artifacts-v1.txt', 2)
    if private.keys() != ga.keys() or private.keys() & shared.keys():
        raise ValueError('Catalog ownership mismatch')
    return private, shared


def managed(path):
    result = {}
    for dep in ET.parse(path).findall('m:dependencyManagement/m:dependencies/m:dependency', NS):
        key = tuple(dep.findtext('m:'+field, default=default, namespaces=NS)
                    for field, default in [('groupId', ''), ('artifactId', ''), ('type', 'jar'), ('classifier', '')])
        version = dep.findtext('m:version', namespaces=NS)
        if not all(key[:2]) or not key[2] or not version or not version.strip() or key in result:
            raise ValueError(f'Invalid or duplicate managed coordinate: {key}')
        result[key] = version
    return result


def report(label, before, after):
    print(f'\n## {label}')
    for key in sorted(before.keys() | after.keys()):
        old, new = before.get(key), after.get(key)
        if old != new:
            print(f'- {key}: {old or "ADDED"} -> {new or "REMOVED"}')
    print(f'Entries: {len(before)} -> {len(after)}')


def historical_runtime(engine, current):
    result = {}
    with zipfile.ZipFile(engine) as archive:
        names = [name for name in archive.namelist() if name.startswith('BOOT-INF/lib/') and name.endswith('.jar')]
        for key in sorted(current):
            group, artifact = key.split(':')
            pattern = re.compile(re.escape(artifact) + r'-(\d[^/]*)\.jar$')
            candidates = [(name, pattern.fullmatch(name.rsplit('/', 1)[-1])) for name in names]
            candidates = [(name, match) for name, match in candidates if match]
            if len(candidates) > 1:
                raise ValueError(f'Ambiguous historical artifact: {key}')
            if not candidates:
                continue
            name, match = candidates[0]
            version = match.group(1)
            with zipfile.ZipFile(io.BytesIO(archive.read(name))) as library:
                metadata = f'META-INF/maven/{group}/{artifact}/pom.properties'
                if metadata in library.namelist():
                    properties = {key: value for line in library.read(metadata).decode().splitlines()
                                  if '=' in line and not line.startswith('#')
                                  for key, value in [line.split('=', 1)]}
                    if (properties.get('groupId'), properties.get('artifactId'), properties.get('version')) != (group, artifact, version):
                        raise ValueError(f'Historical GAV mismatch: {key}')
                else:
                    print(f'Filename-only historical match: {key}:{version}')
            result[key] = version
    return result


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('current', type=Path)
    parser.add_argument('--release', action='store_true', help='Require historical baseline and BOM')
    parser.add_argument('--historical-platform-bom', type=Path)
    baseline = parser.add_mutually_exclusive_group()
    baseline.add_argument('--baseline', type=Path)
    baseline.add_argument('--historical-engine', type=Path)
    parser.add_argument('--boot-bom', type=Path, required=True)
    parser.add_argument('--platform-bom', type=Path, required=True)
    args = parser.parse_args()
    if args.release and (not (args.baseline or args.historical_engine) or not args.historical_platform_bom):
        parser.error('Release audit requires historical catalog or engine, and historical platform BOM')
    if args.baseline and args.baseline.resolve() == args.current.resolve():
        parser.error('Current catalog cannot be its own baseline')
    private, shared = snapshot(args.current)
    print('# Dependency upgrade report')
    if args.baseline:
        old_private, old_shared = snapshot(args.baseline)
        report('Private runtime', old_private, private)
        report('Shared ownership', old_shared, shared)
    elif args.historical_engine:
        with args.historical_engine.open('rb') as engine_file:
            digest = hashlib.sha256()
            for block in iter(lambda: engine_file.read(1024 * 1024), b''):
                digest.update(block)
            print('Historical engine SHA-256:', digest.hexdigest())
        print('Historical projection onto current private coordinates; removed ownership and shared ABI are not verified.')
        report('Historical engine private projection', historical_runtime(args.historical_engine, private), private)
    else:
        print('Baseline absent: structural validation only; release compatibility not verified.')
    boot, platform = managed(args.boot_bom), managed(args.platform_bom)
    if args.historical_platform_bom:
        report('Platform BOM', {':'.join(k): v for k, v in managed(args.historical_platform_bom).items()},
               {':'.join(k): v for k, v in platform.items()})
    differences = {':'.join(k): (boot[k], platform[k]) for k in boot.keys() & platform.keys() if boot[k] != platform[k]}
    print(f'\nShared BOM coordinates: {len(boot.keys() & platform.keys())}')
    for key, (old, new) in sorted(differences.items()):
        print(f'- Override {key}: {old} -> {new}')
    print(f'Private artifacts: {len(private)}; shared contracts: {len(shared)}')
    return int(bool(differences))


if __name__ == '__main__':
    raise SystemExit(main())

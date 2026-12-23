#!/usr/bin/env python3
"""Generate and validate all five japicmp XML reports."""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys
import zipfile

MODULES = ('pacos-base', 'pacos-common', 'pacos-core', 'pacos-config', 'pacos-theme')


def module_jars(repository, version):
    return [repository / 'org/pacos' / module / version / f'{module}-{version}.jar'
            for module in MODULES]


def classpath(engine, output, label, artifacts):
    directory = output / label
    directory.mkdir(exist_ok=False)
    with zipfile.ZipFile(engine) as archive:
        for name in archive.namelist():
            if name.startswith('BOOT-INF/lib/') and name.endswith('.jar'):
                (directory / Path(name).name).write_bytes(archive.read(name))
    return os.pathsep.join(str(path) for path in sorted(directory.glob('*.jar')) + artifacts)


def load_checker():
    spec = importlib.util.spec_from_file_location('abi_check', Path(__file__).with_name('abi-check.py'))
    checker = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(checker)
    return checker


def compare_module(tool, output, module, before, after, old_cp, new_cp, checker):
    report = output / f'{module}.xml'
    log = output / f'{module}.log'
    report.unlink(missing_ok=True)
    command = ['java', '-jar', str(tool), '--old', str(before), '--new', str(after),
               '--old-classpath', old_cp, '--new-classpath', new_cp,
               '--only-incompatible', '--error-on-binary-incompatibility', '--xml-file', str(report)]
    with log.open('w') as stream:
        result = subprocess.run(command, stdout=stream, stderr=subprocess.STDOUT)
    if result.returncode not in (0, 1) or not report.is_file():
        raise RuntimeError(f'ABI comparison failed: {report}')
    found = checker.violations(report)
    if result.returncode == 1 and not found:
        raise RuntimeError(f'ABI tool failed without reported incompatibilities: {report}')
    return str(report)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--exceptions', type=Path, required=True)
    parser.add_argument('--old-engine', type=Path, required=True)
    parser.add_argument('--new-engine', type=Path, required=True)
    parser.add_argument('--repository', type=Path, default=Path.home()/'.m2/repository')
    parser.add_argument('--candidate-version', required=True)
    parser.add_argument('--japicmp', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    policy = json.loads(args.exceptions.read_text())
    if args.candidate_version.removesuffix('-SNAPSHOT') != policy['candidate']:
        parser.error('Candidate version does not match exception registry')
    args.output.mkdir(parents=True, exist_ok=True)
    old, new = module_jars(args.repository, policy['baseline']), module_jars(args.repository, args.candidate_version)
    for path in old + new:
        if not path.is_file():
            raise FileNotFoundError(path)
    old_cp = classpath(args.old_engine, args.output, 'old', old)
    new_cp = classpath(args.new_engine, args.output, 'new', new)
    checker = load_checker()
    reports = [compare_module(args.japicmp, args.output, module, before, after, old_cp, new_cp, checker)
               for module, before, after in zip(MODULES, old, new)]
    return subprocess.call([sys.executable, str(Path(__file__).with_name('abi-check.py')),
                            '--exceptions', str(args.exceptions), *reports])


if __name__ == '__main__':
    raise SystemExit(main())

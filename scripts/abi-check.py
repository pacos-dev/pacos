#!/usr/bin/env python3
"""Gate the five platform ABI reports against an explicit migration registry."""
import argparse
import json
from pathlib import Path
import xml.etree.ElementTree as ET

MODULES = ('pacos-base', 'pacos-common', 'pacos-core', 'pacos-config', 'pacos-theme')


def _report_root(path):
    root = ET.parse(path).getroot()
    if root.tag != 'japicmp' or root.get('ignoreMissingClasses') != 'false':
        raise ValueError(f'Invalid or incomplete ABI report: {path}')
    if root.find('classes') is None:
        raise ValueError(f'Missing classes section: {path}')
    return root


def _change_types(element, expression):
    return {change.get('type') for change in element.findall(expression)
            if change.get('binaryCompatible') == 'false'}


def _member_name(member, kind, path):
    name = member.get('name')
    if not name:
        raise ValueError(f'Member without identity: {path}')
    if kind == 'fields':
        return name
    params = [p.get('type') or p.get('oldType') or p.get('newType')
              for p in member.findall('./parameters/parameter')]
    if any(not param for param in params):
        raise ValueError(f'Parameter without type: {path}')
    return name + '(' + ','.join(params) + ')'


def _class_violations(cls, path):
    name = cls.get('fullyQualifiedName')
    if not name:
        raise ValueError(f'Class without identity: {path}')
    result = set()
    for kind, element in [('fields', 'field'), ('methods', 'method'), ('constructors', 'constructor')]:
        for member in cls.findall(f'./{kind}/{element}'):
            identity = f'{name}.{_member_name(member, kind, path)}'
            result.update(f'{identity}:{change}' for change in
                          _change_types(member, './compatibilityChanges/compatibilityChange'))
    for expression in ('./compatibilityChanges/compatibilityChange',
                       './superclass//compatibilityChange', './interfaces//compatibilityChange',
                       './classType//compatibilityChange'):
        result.update(f'{name}:{change}' for change in _change_types(cls, expression))
    return result


def violations(path):
    result = set()
    for cls in _report_root(path).findall('./classes/class'):
        result.update(_class_violations(cls, path))
    return result


def compare(actual, accepted):
    for item in sorted(actual):
        print(('ACCEPTED' if item in accepted else 'UNAPPROVED') + ': ' + item)
    for item in sorted(accepted.keys() - actual):
        print('STALE EXCEPTION: ' + item)
    return int(bool(actual - accepted.keys() or accepted.keys() - actual))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--exceptions', type=Path, required=True)
    parser.add_argument('reports', type=Path, nargs='+')
    args = parser.parse_args()
    accepted = json.loads(args.exceptions.read_text())['accepted']
    names = [path.stem for path in args.reports]
    if len(names) != len(MODULES) or set(names) != set(MODULES):
        raise ValueError(f'Expected exactly one XML report for each module: {MODULES}; got {names}')
    actual = set()
    for path in args.reports:
        actual.update(violations(path))
    return compare(actual, accepted)


if __name__ == '__main__':
    raise SystemExit(main())

import importlib.util
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('abi_check', Path(__file__).with_name('abi-check.py'))
abi = importlib.util.module_from_spec(spec)
spec.loader.exec_module(abi)


def xml(change='FIELD_TYPE_CHANGED', missing='false'):
    return f'''<japicmp ignoreMissingClasses="{missing}"><classes><class fullyQualifiedName="a.B"><compatibilityChanges/><fields><field name="field"><compatibilityChanges><compatibilityChange binaryCompatible="false" type="{change}"/></compatibilityChanges></field></fields></class></classes></japicmp>'''


class AbiCheckTest(unittest.TestCase):
    def test_gate_requires_five_complete_reports_and_exact_exceptions(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            exceptions = root / 'exceptions.json'
            member = 'a.B.field:FIELD_TYPE_CHANGED'
            exceptions.write_text(json.dumps({'accepted': {member: 'approved'}}))
            reports = [root / (name + '.xml') for name in abi.MODULES]
            for i, report in enumerate(reports):
                report.write_text(xml() if i == 0 else '<japicmp ignoreMissingClasses="false"><classes/></japicmp>')
            args = ['abi-check.py', '--exceptions', str(exceptions), *map(str, reports)]
            with patch('sys.argv', args):
                self.assertEqual(0, abi.main())
                reports[0].write_text(xml('METHOD_REMOVED'))
                self.assertEqual(1, abi.main())
                reports[0].write_text(xml(missing='true'))
                with self.assertRaises(ValueError):
                    abi.main()
                reports[0].write_text('<broken')
                with self.assertRaises(Exception):
                    abi.main()
                reports[0].unlink()
                with self.assertRaises(FileNotFoundError):
                    abi.main()
            with patch('sys.argv', args[:-1]):
                with self.assertRaises(ValueError):
                    abi.main()


if __name__ == '__main__':
    unittest.main()

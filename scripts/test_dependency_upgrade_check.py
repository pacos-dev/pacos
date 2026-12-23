import contextlib
import importlib.util
import io
from pathlib import Path
import tempfile
import unittest
import zipfile
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('upgrade', Path(__file__).with_name('dependency-upgrade-check.py'))
upgrade = importlib.util.module_from_spec(spec)
spec.loader.exec_module(upgrade)


class DependencyUpgradeCheckTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.current = self.root / 'current'
        self.current.mkdir()
        self.write_catalog(self.current, '1.0')
        self.boot = self.root / 'boot.xml'
        self.platform = self.root / 'platform.xml'
        self.write_bom(self.boot, '1.0')
        self.write_bom(self.platform, '1.0')

    def write_catalog(self, directory, version):
        for name, value in [('platform-isolated-versions-v1.txt', 'g:private:'+version), ('platform-isolated-artifacts-v1.txt', 'g:private'), ('shared-contracts-v1.txt', 'g:shared')]:
            (directory / name).write_text('version=1\n'+value+'\n')

    def write_bom(self, path, version):
        path.write_text(f'<project xmlns="http://maven.apache.org/POM/4.0.0"><dependencyManagement><dependencies><dependency><groupId>g</groupId><artifactId>a</artifactId><version>{version}</version></dependency></dependencies></dependencyManagement></project>')

    def run_check(self, *extra):
        output = io.StringIO()
        with patch('sys.argv', ['check', str(self.current), '--boot-bom', str(self.boot), '--platform-bom', str(self.platform), *extra]), contextlib.redirect_stdout(output):
            status = upgrade.main()
        return status, output.getvalue()

    def test_whenCatalogsMatchThenPass(self):
        status, output = self.run_check()
        self.assertEqual(0, status)
        self.assertIn('Baseline absent', output)

    def test_release_requires_historical_baseline_and_bom(self):
        with self.assertRaises(SystemExit):
            self.run_check('--release')

    def test_current_catalog_cannot_be_own_baseline(self):
        with self.assertRaises(SystemExit):
            self.run_check('--baseline', str(self.current))

    def test_duplicate_managed_coordinate_rejected(self):
        content = self.platform.read_text()
        dependency = content.split('<dependency>')[1].split('</dependency>')[0]
        self.platform.write_text(content.replace('</dependencies>', '<dependency>' + dependency + '</dependency></dependencies>'))
        with self.assertRaises(ValueError):
            self.run_check()

    def test_whenVersionOverrideThenFail(self):
        self.write_bom(self.platform, '2.0')
        status, output = self.run_check()
        self.assertEqual(1, status)
        self.assertIn('Override g:a', output)

    def test_whenBaselineChangesThenReport(self):
        baseline = self.root / 'baseline'
        baseline.mkdir()
        self.write_catalog(baseline, '0.9')
        status, output = self.run_check('--baseline', str(baseline))
        self.assertEqual(0, status)
        self.assertIn('g:private: 0.9 -> 1.0', output)

    def test_whenHistoricalEngineProvidedThenReportVersion(self):
        engine = self.root / 'engine.jar'
        library = io.BytesIO()
        with zipfile.ZipFile(library, 'w') as archive:
            archive.writestr('META-INF/maven/g/private/pom.properties', 'groupId=g\nartifactId=private\nversion=0.9\n')
        with zipfile.ZipFile(engine, 'w') as archive:
            archive.writestr('BOOT-INF/lib/private-0.9.jar', library.getvalue())
        status, output = self.run_check('--historical-engine', str(engine))
        self.assertEqual(0, status)
        self.assertIn('g:private: 0.9 -> 1.0', output)
        self.assertIn('Historical engine SHA-256:', output)

    def test_whenHistoricalGavDiffersThenReject(self):
        engine = self.root / 'engine.jar'
        library = io.BytesIO()
        with zipfile.ZipFile(library, 'w') as archive:
            archive.writestr('META-INF/maven/g/private/pom.properties', 'groupId=g\nartifactId=private\nversion=2.0\n')
        with zipfile.ZipFile(engine, 'w') as archive:
            archive.writestr('BOOT-INF/lib/private-0.9.jar', library.getvalue())
        with self.assertRaises(ValueError):
            upgrade.historical_runtime(engine, {'g:private': '1.0'})

    def test_whenOwnershipOverlapsThenReject(self):
        (self.current / 'shared-contracts-v1.txt').write_text('version=1\ng:private\n')
        with self.assertRaises(ValueError):
            upgrade.snapshot(self.current)

    def test_whenDuplicateCoordinateThenReject(self):
        (self.current / 'platform-isolated-versions-v1.txt').write_text('version=1\ng:private:1\ng:private:2\n')
        with self.assertRaises(ValueError):
            upgrade.snapshot(self.current)

    def test_whenCatalogHeaderInvalidThenReject(self):
        (self.current / 'shared-contracts-v1.txt').write_text('version=2\ng:shared\n')
        with self.assertRaises(ValueError):
            upgrade.snapshot(self.current)

    def test_whenGaAndGavDifferThenReject(self):
        (self.current / 'platform-isolated-artifacts-v1.txt').write_text('version=1\ng:other\n')
        with self.assertRaises(ValueError):
            upgrade.snapshot(self.current)


if __name__ == '__main__':
    unittest.main()

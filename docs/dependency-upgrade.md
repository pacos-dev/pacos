# Dependency upgrade procedure

Mandatory release gate for ADR-180. Spring Boot BOM owns managed versions; PacOS supplements it. Do not edit generated catalogs or bypass exact GAV checks.

1. Archive the last released pacos-config catalog resources and effective BOM. For releases before generated GAV catalogs, reconstruct the baseline from the released engine and
   ownership catalog; do not substitute the candidate as baseline.
2. Change the BOM, build/install it, then run `mvn -B -pl engine,pacos-plugin-packaging -am clean install`. Engine verify checks every generated private GAV. Generate effective
   POMs for Spring Boot dependencies and PacOS BOM using `help:effective-pom -Doutput=...`.
3. Run
   `python3 scripts/dependency-upgrade-check.py pacos-config/target/classes/META-INF/pacos --baseline /path/to/released/catalogs --boot-bom /tmp/boot-effective.xml --platform-bom /tmp/platform-effective.xml`.
   Review all additions, removals and version changes. Any BOM override fails the check; an intentional override requires documented policy and explicit review before changing the
   gate. Baseline-free execution is only structural validation.
4. Run `python3 pacos-plugin-packaging/packaging-fixtures/verify.py`; rebuild representative V2 plugins and verify descriptors, ownership, exact GAV and archive integrity. Test
   previously released plugin
   binaries without rebuilding, including Legacy/V1 while supported. An exact-GAV incompatibility blocks release until a compatibility or coordinated upgrade policy is approved.
5. On disposable copies of existing platform and plugin databases, validate migration history, run repair/migrate as production does, verify data and new migrations. Never use live
   user databases for this gate.
6. Run standard reactor tests, browser E2E and opt-in isolation experiments with real plugin artifacts. Exercise concurrent plugins, install/start/stop/restart/uninstall and
   session expiry. Check threads and heap roots; distinguish strong retention from soft caches. Diagnostic GC is not a production setting or a substitute for default-GC
   observations.
7. Verify standalone engine build against installed dependencies. Record versions, reports, skipped tests, database evidence and compatibility decisions in the release issue. Do
   not release with missing evidence or unresolved failures.

The dependency-upgrade workflow automates structural and build checks; historical binaries, database copies and real-plugin experiments remain explicit release gates until their
inputs are provisioned in CI.

## Binary compatibility gate

Compare released and candidate JARs of pacos-base, pacos-common, pacos-core, pacos-config and pacos-theme using japicmp 0.23.1 with complete old and new runtime classpaths,
`--only-incompatible --error-on-binary-incompatibility`. Do not ignore missing classes. Preserve all five reports and verify the comparison completed. For the 3.8.0 to 3.9.0
migration, run `python3 scripts/abi-check.py --exceptions docs/compatibility/abi-exceptions-3.8-to-3.9.json /path/to/reports/pacos-*.log`. Unknown changes and stale exceptions
block the gate. Exceptions apply only to the named migration and exact members; they do not establish behavioral compatibility.

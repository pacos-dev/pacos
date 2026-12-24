# PacOS release checklist

Create a GitHub issue using the Release template. Record evidence in the issue. Do not check off failed or unverified steps.

## 1. Preparation

- [ ] Confirm release version, milestone and scope.
- [ ] Review open issues, API/SPI changes and plugin compatibility.
- [ ] Update user and developer documentation, upgrade instructions and screenshots.
- [ ] Prepare release notes and What's New summary.
- [ ] Review documentation PR.

## 2. Release candidate

- [ ] Verify Jenkins build, unit tests, integration tests and coverage.
- [ ] Verify SonarQube Quality Gate and applicable security checks.
- [ ] Verify fresh installation and upgrade from the supported previous version.
- [ ] Verify manual and automatic updates, including plugin autostart.
- [ ] Verify plugin compatibility, Isolated V2 packaging and shared contract GAVs.
- [ ] Verify plugin uninstall and classloader cleanup.
- [ ] Verify browser E2E and light/dark appearance.
- [ ] Approve release PR and merge to main.

## 3. Release build

- [ ] Set final platform, engine and dependency versions in POMs and modules.json and Dockerfile.
- [ ] Set final engine verision in [pom.xml](../../engine/pom.xml) and e2e-test [pom.xml](../../e2e-tests/pom.xml)
- [ ] Verify release coordinates and absence of unintended SNAPSHOT dependencies.
- [ ] Verify final main build, E2E and SonarQube Quality Gate.
- [ ] Record validated commit SHA and create release tag.

## 4. Publication

- [ ] Deploy Maven release artifacts to Nexus using Jenkinsfile-deploy.
- [ ] Verify all artifacts referenced by modules.json are available in Nexus before publishing the manifest.
- [ ] Publish and verify modules.json in the release repository.
- [ ] Publish standalone JAR and verify download.
- [ ] Publish versioned container image and record digest.
- [ ] Publish documentation and verify release page.
- [ ] Publish GitHub Release with release notes and documentation links.

## 5. Deployment and verification

- [ ] Verify backup, migration compatibility and recovery plan.
- [ ] Approve deployment and deploy validated image to Kubernetes.
- [ ] Verify rollout, readiness, logs and smoke tests.
- [ ] Verify public downloads and update discovery.
- [ ] Verify fresh installation and upgrade using published artifacts.
- [ ] Record evidence, known limitations and follow-up issues.
- [ ] Announce release and close release issue.

Stop promotion on failed checks. Never overwrite published release coordinates. Never store credentials in release issues.

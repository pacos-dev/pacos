# PacOS release process

Status: draft — review and complete before the next release.

Create a separate GitHub issue using the Release template for each version. The playbook defines the procedure; the issue records execution and evidence. Do not mark a step complete merely because a build was triggered.

## 1. Preparation

- Confirm target version, scope, milestone and release owner.
- Review open issues, API/SPI changes, plugin compatibility, security and migration risks.
- Record candidate commit and supported plugin versions.

Record the go/no-go decision and scope before proceeding.

## 2. Documentation

- Update user and developer documentation, screenshots and upgrade instructions.
- Prepare canonical version-specific release notes.
- Update What's New summary and verify links.
- Review documentation PR before release approval.

Documentation must be reviewed before release approval. Maintain one canonical release notes source; use What's New as a summary with links. TODO: confirm documentation repository, publication job and canonical URL policy.

## 3. Quality assurance

- Verify Jenkins build, unit and integration tests and coverage.
- Review SonarQube results and applicable CodeQL/security checks.
- Test fresh installation, upgrade and automatic updates.
- Verify plugin compatibility and light/dark appearance.

Jenkinsfile builds with the production Maven profile and coverage. Sonar analysis runs on main and supports explicit opt-in on other branches/PRs. Consult the current pipeline; failed checks block promotion.

## 4. Build and publication

- Confirm release versions and dependency alignment.
- Merge approved release PR to main.
- Verify main build, browser E2E and SonarQube Quality Gate.
- Record validated SHA and create release tag.
- Publish and verify Maven artifacts in Nexus.
- Publish versioned container image and record immutable digest.
- Publish GitHub Release with canonical documentation links.

Jenkinsfile-deploy uses Maven clean deploy and managed settings. A failed Quality Gate blocks publication. Tag the validated commit, not a later unrelated commit. TODO: document exact version bump commands, tag convention, job names, packaging targets and container publication workflow.

### PacOS 3.7.0 update from 3.6.0

The public [module manifest](../../pacos-config/modules.json) starts the 3.6.0 engine with
`pacos-upgrade-bridge`. The bridge downloads the [target modules](../../pacos-upgrade-bridge/src/main/resources/META-INF/pacos/upgrade-target.json),
replaces the active module records in one transaction, and exits so the existing starter can launch 3.7.0.
If staging fails, the 3.6.0 engine can run and the next restart retries the transition.
`SYSTEM_VERSION` is set by the old updater before the transition, so verify the active rows in `APP_MODULE`
and the running engine when checking whether the transition finished.

The deployment job publishes the public manifest only after the Maven reactor has deployed all JARs.

For a development branch, the engine and platform JARs must all have SNAPSHOT
coordinates and be published to the configured snapshot repository before
publishing the matching module manifest. On RELEASE_3.8 the engine coordinate
is 25.3.7-SNAPSHOT and the platform modules are 3.8.0-SNAPSHOT. Keep the manifest
aligned with the deployed coordinates when preparing a stable release.
Do not publish development artifacts under existing immutable release
coordinates. A snapshot repository must retain the builds needed for restart
and recovery; publishing a newer build does not replace active local JARs.
The starter resolves each Maven artifact independently; avoid concurrent
deployments of the same snapshot base while installing/updating.
For a manual release, run the same `deploy-file@deploy-json` execution after verifying the artifacts are available
from the repository clients use. Validate the panel update with a 3.6.0 starter before publishing the manifest.
Clients on 3.6.0 fetch the latest manifest, so any later manifest offered to them must still support the transition.

### PacOS 3.8.0 upgrade from 3.6.0 and 3.7.0

Keep the development SNAPSHOT manifest separate from the public release
bootstrap manifest. The candidate [release manifest](../../pacos-config/modules-release.json)
uses the published 3.7.0 modules plus the 3.8.0 upgrade bridge. The bridge
uses the legacy engine's interfaces before Spring starts, stages all target
modules, commits their configuration and SYSTEM_VERSION together, and
executes HSQLDB CHECKPOINT before exiting. No user intervention or starter
replacement is required once the legacy updater has activated the bridge.

Before promoting the release:
- Align the final platform/bridge coordinates with 3.8.0 and the engine
  coordinate with the bridge's [target manifest](../../pacos-upgrade-bridge/src/main/resources/META-INF/pacos/upgrade-target.json).
  The candidate engine coordinate is 25.3.8; 25.3.7 is already published
  and must not be overwritten. Keep SNAPSHOT coordinates unchanged until
  the release version bump.
- Deploy all target JARs and the bridge before switching the public
  module manifest. At the stable release cut use modules-release.json
  as modules.json and select the release repository in deploy-json.
  Do not publish the bridge bootstrap manifest in the SNAPSHOT repository.
- Verify upgrades from unmodified 3.6.0 and 3.7.0 starters through the
  existing scheduler and manual update panel. Verify fresh stable
  installation too, plus recovery after interruption of artifact staging.
- Verify the actual engine JAR and loader.path, durable active module rows,
  Flyway migration, existing login and no repeated update offer.
- If the old updater fails to activate the bridge at all, the bridge
  cannot repair that state. Successful repeated tests do not guarantee
  recovery from every legacy process-kill timing. Preserve the release
  gate until the legacy activation and retry behavior have been assessed.

## 5. Deployment

- Verify backup, migration compatibility and rollback plan.
- Approve deployment.
- Publish documentation and verify release page.
- Deploy validated image to target Kubernetes environment.
- Verify rollout, logs, readiness and smoke tests.

Record the currently deployed image/version and verify backups. Smoke tests should include login, guest access if enabled, settings and representative plugin workflows. If verification fails, stop promotion and follow the approved recovery procedure; do not assume migrations are reversible. TODO: add environment-specific deployment commands, backup and restore steps, and rollback criteria.

## 6. Post-release

- Verify public artifacts, release links and update discovery.
- Record follow-up issues and announce release if applicable.
- Close release issue after verification.

Record evidence and unresolved issues before closing.

## Release evidence

- Target version
- Release owner
- Milestone
- Candidate SHA
- Release SHA / tag
- Documentation PR
- Jenkins build
- SonarQube Quality Gate
- Security / E2E results
- GitHub Release
- Nexus artifacts
- Container tag / digest
- Target environment and deployment result
- Backup / rollback reference
- Known limitations
- Go/no-go decision

Never store credentials or tokens in release issues or this playbook.

## Related files

- [CI/CD configuration](../ci-cd.md)
- [Jenkins build pipeline](../../Jenkinsfile)
- [Jenkins artifact deployment](../../Jenkinsfile-deploy)
- [Release issue template](../../.github/ISSUE_TEMPLATE/release.md)

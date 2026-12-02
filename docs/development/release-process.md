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

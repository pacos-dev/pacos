---
name: Release
about: Prepare, validate, publish and deploy a PacOS release
title: "Release <version>"
---

Follow the [release playbook](https://github.com/pacos-dev/pacos/blob/main/docs/development/release-process.md). Record evidence before marking tasks complete.

## 1. Preparation

- [ ] Confirm target version, scope, milestone and release owner
- [ ] Review open issues, API/SPI changes, plugin compatibility, security and migration risks
- [ ] Record candidate commit and supported plugin versions

## 2. Documentation

- [ ] Update user and developer documentation, screenshots and upgrade instructions
- [ ] Prepare canonical version-specific release notes
- [ ] Update What's New summary and verify links
- [ ] Review documentation PR before release approval

## 3. Quality assurance

- [ ] Verify Jenkins build, unit and integration tests and coverage
- [ ] Review SonarQube results and applicable CodeQL/security checks
- [ ] Test fresh installation, upgrade and automatic updates
- [ ] Verify plugin compatibility and light/dark appearance

## 4. Build and publication

- [ ] Confirm release versions and dependency alignment
- [ ] Merge approved release PR to main
- [ ] Verify main build, browser E2E and SonarQube Quality Gate
- [ ] Record validated SHA and create release tag
- [ ] Publish and verify Maven artifacts in Nexus
- [ ] Publish versioned container image and record immutable digest
- [ ] Publish GitHub Release with canonical documentation links

## 5. Deployment

- [ ] Verify backup, migration compatibility and rollback plan
- [ ] Approve deployment
- [ ] Publish documentation and verify release page
- [ ] Deploy validated image to target Kubernetes environment
- [ ] Verify rollout, logs, readiness and smoke tests

## 6. Post-release

- [ ] Verify public artifacts, release links and update discovery
- [ ] Record follow-up issues and announce release if applicable
- [ ] Close release issue after verification

## Release metadata and evidence

- Target version:
- Release owner:
- Milestone:
- Candidate SHA:
- Release SHA / tag:
- Documentation PR:
- Jenkins build:
- SonarQube Quality Gate:
- Security / E2E results:
- GitHub Release:
- Nexus artifacts:
- Container tag / digest:
- Target environment and deployment result:
- Backup / rollback reference:
- Known limitations:
- Go/no-go decision:

# Changelog

All notable changes to `hyperframes-gradle` are documented in this file.

The format is based on [Keep a Changelog 1.1.0](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Changed

- Re-pinned workspace catalogue to 0.0.281 and conventions workspace plugin to 0.0.62; locks refreshed.
- CNV-20.7 — replaced the local `HyperframesPluginPublicationTest` guard copy with the convention `verifyPublishedPin` guard (configured from the published workspace catalogue) and activated `verifyNoGuardDuplication`.
- Durable activation of `verifyWorkspaceBomPin` and `verifyCentralPortalCentralized` guards.
- Adoption of the `education.cccp.build.borough.plugin` convention facade
  (CNV-27 rollout): `gradle-plugin`, `publishing`, `quality`, `lint`, `kover`
  and `hygiene` are composed through a single plugin id; `functional-test` and
  `smoke` remain explicit opt-ins.

### Added

- Adoption of the `education.cccp.build.hygiene` convention (CNV-HYG-3 rollout)
  via conditional `includeBuild` source substitution, `CHANGELOG.md` validation
  and SHA-pinned GitHub Actions.
- Composite action `.github/actions/checkout-conventions-source`.

### Validation

- Local gates: `compileKotlin compileTestKotlin validatePlugins --no-daemon`
  green.
- CI proof: manual workflow run documented in the session report.

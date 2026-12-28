# Dependency Governance

## Goal

Make dependency resolution reproducible and make dependency integrity reviewable without committing generated checksums blindly.

## Current rollout

- Gradle dependency locking is enabled for every subproject configuration.
- CI resolves the same verification build used for tests, lint and APK assembly with `--write-locks`.
- CI generates SHA-256 dependency verification metadata with `--write-verification-metadata sha256`.
- The generated `gradle.lockfile` files and `gradle/verification-metadata.xml` are uploaded as a short-lived Actions artifact for review.
- CI validates lockfile presence and pinned selectors, the Gradle verification XML namespace/configuration, unique component coordinates, artifact entries, and SHA-256 checksum format.
- Latest validation run: [CI run #122](https://github.com/lixg94/jiangu-android/actions/runs/52212343793) passed on 2026-12-28. Its generated artifact is [gradle-dependency-governance](https://github.com/lixg94/jiangu-android/actions/runs/52212343793) (artifact ID `18016707354`, SHA-256 `06482d770446cc37d73f26c5279bf1619473f7705e4a66d4ee138d5506ae0bcc`); this artifact has not yet been downloaded and reviewed.

## Required follow-up before enforcement

1. Download artifact `18016707354` from CI run #122 and inspect all lockfiles and checksum entries; verify its digest before adoption.
2. Confirm that only expected repositories and artifacts are represented; investigate duplicate or unexpected coordinates.
3. Commit the reviewed lockfiles and verification metadata to the repository.
4. Remove metadata-generation flags from normal CI and run the same verification build in strict verification mode.
5. Confirm a clean build passes using only committed lock/checksum metadata.

### Artifact review record (CI run #110)

The generated artifact was downloaded and structurally inspected before adoption:

- `app/gradle.lockfile`: 255 dependency entries.
- `core/designsystem/gradle.lockfile`: 217 dependency entries.
- `core/domain/gradle.lockfile`: 31 dependency entries.
- `gradle/verification-metadata.xml`: 462 unique component coordinates and 753 SHA-256 artifact checksums; all checksum values are 64-character lowercase hexadecimal strings.
- No dynamic-version selectors or SNAPSHOT markers were found in the generated lock entries.
- The metadata sets `verify-metadata=true` and `verify-signatures=false`. Signature verification is therefore not part of this baseline; checksum verification only protects against unexpected artifact-byte changes relative to the reviewed metadata.

This is a structural review, not a semantic approval of every transitive dependency. The baseline remains uncommitted until the complete generated files are placed in the branch and reviewed as source changes.

Generated metadata is not trusted merely because CI produced it. It must be reviewed before it becomes the committed integrity baseline.

## Policy

- Keep plugin and library versions explicitly declared or centrally versioned.
- Do not use dynamic versions, changing modules, or unpinned snapshots.
- Update lockfiles and checksums only alongside an intentional dependency update.
- Never put credentials, private repository tokens, or user data in dependency metadata.
- Dependency verification checks artifact integrity against reviewed checksums; it does not prove that an upstream artifact is benign.

## Scope

This rollout covers dependencies resolved by the CI verification build. Additional configurations and future modules must be resolved in CI and added to the lock baseline before they are considered covered.

# Dependency Governance

## Goal

Make dependency resolution reproducible and make dependency integrity reviewable without committing generated checksums blindly.

## Current rollout

- Gradle dependency locking is enabled for every subproject configuration.
- CI resolves the same verification build used for tests, lint and APK assembly with `--write-locks`.
- CI generates SHA-256 dependency verification metadata with `--write-verification-metadata sha256`.
- The generated `gradle.lockfile` files and `gradle/verification-metadata.xml` are uploaded as a short-lived Actions artifact for review.

## Required follow-up before enforcement

1. Download the artifact from a successful CI run and inspect all lockfiles and checksum entries.
2. Confirm that only expected repositories and artifacts are represented; investigate duplicate or unexpected coordinates.
3. Commit the reviewed lockfiles and verification metadata to the repository.
4. Remove metadata-generation flags from normal CI and run the same verification build in strict verification mode.
5. Confirm a clean build passes using only committed lock/checksum metadata.

Generated metadata is not trusted merely because CI produced it. It must be reviewed before it becomes the committed integrity baseline.

## Policy

- Keep plugin and library versions explicitly declared or centrally versioned.
- Do not use dynamic versions, changing modules, or unpinned snapshots.
- Update lockfiles and checksums only alongside an intentional dependency update.
- Never put credentials, private repository tokens, or user data in dependency metadata.
- Dependency verification checks artifact integrity against reviewed checksums; it does not prove that an upstream artifact is benign.

## Scope

This rollout covers dependencies resolved by the CI verification build. Additional configurations and future modules must be resolved in CI and added to the lock baseline before they are considered covered.

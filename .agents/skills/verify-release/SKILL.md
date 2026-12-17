---
name: verify-release
description: Check Veylthread release readiness or diagnose a release workflow, tag, signed APK, or published artifacts.
---

Use the release procedure in CONTRIBUTING.md and the workflow under .github/workflows/release.yml. When diagnosing a run, check that it targeted master and that the selected bump produced the expected version. If the run created a tag, check that it points to the commit verified by that run and derive the Android version with scripts/version.sh. Run the verification tasks for the affected components and check the APK signature and SHA256SUMS when the release files are available.

Check that GitHub Releases lists the signed APK, both server archives, and SHA256SUMS for the tag. Treat the device acceptance checks in docs/spec/system.md as pending until they have been run on physical devices. A verification request does not authorize creating tags, uploading files, publishing, or changing visibility. Never print signing secrets.

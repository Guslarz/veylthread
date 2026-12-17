---
name: verify-release
description: Check Veylthread release readiness or diagnose a release workflow, tag, signed APK, or published artifacts.
---

Use the release procedure in CONTRIBUTING.md and the workflow under .github/workflows/release.yml. Check that the tag points to master and derive the Android version with scripts/version.sh. Run the verification tasks for the affected components and check the signatures and SHA256SUMS of the release files when available.

Check that GitHub Releases lists the signed APK, both server archives, and SHA256SUMS for the tag. Treat physical-device checks from docs/spec/mvp.md as pending unless actually performed. A verification request does not authorize creating tags, uploading files, publishing, or changing visibility. Never print signing secrets.

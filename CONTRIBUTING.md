# Contributing to Veylthread

## From issue to change

Write repository documentation and GitHub issue titles and descriptions in English.

A GitHub issue briefly describes a problem or desired outcome and gives the essential context. When you start working on it, add or update the relevant specification in [docs/spec/](docs/spec/). Record the expected behavior and verifiable acceptance criteria. Update the user documentation if the installation, usage, or upgrade steps change. In the pull request, link the issue and specification and record the checks you ran.

The [MVP specification](docs/spec/mvp.md) defines the agreed scope of the first release. Write later specifications as part of the work on their corresponding issues. Repository skills are in [.agents/skills/](.agents/skills/).

## Local verification

Use Linux with Go 1.26.12 for the server and JDK 17 LTS for Android. The Android SDK requires the `platforms;android-37.1` and `build-tools;36.0.0` packages. The Gradle Wrapper selects the Gradle version. Set `ANDROID_HOME` or specify the SDK path in `android/local.properties`.

```sh
(cd server && go vet ./... && go test -race ./...)
scripts/build-server.sh
(cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug)
```

Find the debug APK in `android/app/build/outputs/apk/debug/` and the server archives in `dist/`. The debug APK has its own package ID and can be installed alongside the release APK. The [MVP acceptance criteria](docs/spec/mvp.md#acceptance-criteria) describe the checks to run on physical devices.

## GitHub setup and first release

1. Create a GitHub repository, push `master`, and enable Issues and Actions. If you enable branch protection, you can require the `verify` check before merging.
2. Generate an APK signing key once, before the first release. Use the JDK command below or select **Build → Generate Signed Bundle / APK → APK → Create new** in Android Studio. Keep a backup of the keystore and passwords in a secure location. For PKCS12, use the same password for the keystore and the key.

   ```sh
   keytool -genkeypair -storetype PKCS12 -keystore veylthread-release.p12 \
     -alias veylthread -keyalg RSA -keysize 3072 -validity 10000
   ```

3. In **Settings → Secrets and variables → Actions**, add `ANDROID_KEYSTORE_BASE64`, `ANDROID_STORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. The first secret contains the Base64-encoded keystore file. The GitHub CLI can receive it without printing it to the screen. Run the command from a checkout of the intended GitHub repository.

   ```sh
   base64 -w0 veylthread-release.p12 | gh secret set ANDROID_KEYSTORE_BASE64
   ```

4. In **Actions → Release → Run workflow**, select the `master` branch and set `bump` to `patch`, `minor` (the default), or `major`. The workflow increments the highest valid version tag in the repository. If there are no version tags, it starts at `v0.0.0`, so the default produces `v0.1.0`.
5. GitHub Actions runs `verify`, signs the APK, builds the ARM64 and ARMv7 server archives, and generates checksums. After the build succeeds, it creates the new tag and publishes the files to GHCR and GitHub Releases. The workflow token needs the `packages: write` permission. For public distribution, change the GHCR package visibility after the first publication. Package visibility is set independently of repository visibility.

The tag sets the version for both the client and the server. The Android version code is `MAJOR * 1000000 + MINOR * 1000 + PATCH + 1`. The [version.sh](scripts/version.sh) script enforces the format and range.

Keep using the same signing key for future updates. After the first release, test installation. After the next release, test upgrading on the phone and, if the package is intended to be public, downloading from GHCR without signing in.

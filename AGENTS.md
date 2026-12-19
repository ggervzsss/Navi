# Navi releases

## Versioning and documentation

- Set the release version in [app/build.gradle.kts](app/build.gradle.kts). Use `major.minor.patch` with a minor bump for new capabilities, a patch for fixes or refinements and a major bump for breaking changes. Give each new release, including prereleases, the next Android version code. Keep the existing version for changes limited to tests or documentation.
- Update [Navi’s changelog](documents/Navi-Changelog.docx) for every release. Keep one chronological entry per version. For a revision of the same version, update its entry and identify what changed. Verify the date, name and code against the build and release records. Preserve earlier entries, refresh the summary and page headers and footers, then render and check every page.
- Update the [README](README.md) and relevant guides. Save results, fixes and remaining gaps in `verification/<versionName>.md`. Record what shipped and how it was tested. Omit development prompts.

## Verification

- For app, resource, dependency or build changes, follow the [acceptance guide](verification/ACCEPTANCE.md). Build the exact working tree, run the affected tests and drive the feature, a failure case and a neighboring flow. Report the device, results, skips and limitations.
- Prefer an authorized physical phone. Select it by current serial and ask if ambiguous. Confirm disruptive actions first, preserve personal data and restore state even on failure. Use an emulator when no phone is reachable and identify pending physical checks.
- For documentation alone, check affected paths, instructions, links and release details. Exercise changed commands where feasible. No app build or installation is required.

## Automatic release installation

After every app implementation, build and test the release, then automatically install the verified production-signed APK on both the **Infinix NOTE 12 (X670)** and **Infinix HOT 70 (X6895)**. This is standing authorization for routine installation. Honor build-only, skip-install and device-specific instructions. Skip installation for documentation-only or test-only changes.

- Verified uncommitted changes are eligible. Build once with `./gradlew :app:assembleRelease`. Record the base Git revision, whether the build includes uncommitted changes and the APK SHA-256 in the version report. The embedded revision alone cannot identify local edits. If build inputs change, rebuild and repeat the affected checks.
- Verify `app/build/outputs/apk/release/app-release.apk` against the expected app ID (`app.navi.android`), version name, version code and production signing certificate. Use that exact APK for both phones. Never substitute a debug build.
- Check `adb devices -l`, device identity and active Android user for each phone independently. Set `SERIAL` to its current authorized serial. Never guess between devices or deploy the release to an emulator.
- For each existing installation, capture its version, checksum, signing identity, install time, data directory identifiers and relevant Navi settings. Skip an identical APK. Block downgrades and incompatible signatures. With user 0 active, update in place using `adb -s "$SERIAL" install --user 0 -r app/build/outputs/apk/release/app-release.apk`. Never uninstall Navi or clear its data as part of this workflow.
- Verify the installed version and APK SHA-256. Confirm updates retained the installation, preferences, accessibility state and Quick Settings configuration. Check setup and, when enabled and visible, [test the floating controls, dismissal and Back](verification/ACCEPTANCE.md#smoke-check). Respect paused or disabled states.
- If one phone is unavailable, ambiguous or blocked, retain the signed APK and continue on the other phone. Report each phone’s result and any outstanding checks before the suggested commit message.

## Commit messages

Commit only with the user's explicit approval. Push only with the user's explicit approval. Installation authorization covers neither action.

After each implementation, inspect the status, staged and unstaged diffs and relevant untracked files. Suggest one ready-to-copy Conventional Commit covering all uncommitted changes. Recheck after a commit or push. If clean, report that there is nothing to commit.

Use a single fenced text block. Match the detail to the change.

- Start with an imperative `type(scope): summary` subject. Name the Navi version for a release.
- Leave a blank line and explain the problem and its impact. Group implementation details under descriptive headings with action-led bullets. Include migration or compatibility effects where relevant.
- Add a testing and verification section. Name the builds, devices, results and remaining gaps. Distinguish tests added from tests run.
- Wrap the body near 72 characters. Check it against the diff and release records. For releases, end with `Release: <versionName> (versionCode <versionCode>)`.

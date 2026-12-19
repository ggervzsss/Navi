# Navi releases

## Versioning and documentation

- Set the release version in [app/build.gradle.kts](app/build.gradle.kts). Use `major.minor.patch` with a minor bump for new capabilities, a patch for fixes or refinements and a major bump for breaking changes. Give each new release, including prereleases, the next Android version code. Keep the existing version for changes limited to tests or documentation.
- Update [Navi’s changelog](documents/Navi-Changelog.docx) for every release. Keep one chronological entry per version. For a revision of the same version, update its entry and identify what changed. Verify the date, name and code against the build and release records. Preserve earlier entries, refresh the summary and page headers and footers, then render and check every page.
- Update the [README](README.md) and relevant guides. Save results, fixes and remaining gaps in `verification/<versionName>.md`. Record what shipped and how it was tested. Omit development prompts.
- Build the signed APK from the committed source. Check the embedded revision, app ID, version and signing certificate before installing. Record the APK checksum in the version report.

## Verification

- For app, resource, dependency or build changes, follow the [acceptance guide](verification/ACCEPTANCE.md). Build the exact revision, run the affected tests and drive the feature, a failure case and a neighboring flow. Report the device, results, skips and limitations.
- Prefer an authorized physical phone. Select it by current serial and ask if ambiguous. Confirm disruptive actions first, preserve personal data and restore state even on failure. Use an emulator when no phone is reachable and identify pending physical checks.
- For documentation alone, check affected paths, instructions, links and release details. Exercise changed commands where feasible. No app build or installation is required.

## Commit messages

After each implementation, inspect the status, staged and unstaged diffs and relevant untracked files. Suggest one ready-to-copy Conventional Commit covering all uncommitted changes. Recheck after a commit or push. If clean, report that there is nothing to commit. Commit or push only on request.

Use a single fenced text block. Match the detail to the change.

- Start with an imperative `type(scope): summary` subject. Name the Navi version for a release.
- Leave a blank line and explain the problem and its impact. Group implementation details under descriptive headings with action-led bullets. Include migration or compatibility effects where relevant.
- Add a testing and verification section. Name the builds, devices, results and remaining gaps. Distinguish tests added from tests run.
- Wrap the body near 72 characters. Check it against the diff and release records. For releases, end with `Release: <versionName> (versionCode <versionCode>)`.

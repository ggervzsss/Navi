# Working on Navi

## End-to-end testing after every implementation

The agent that implements a change owns its verification. Run the following workflow after every change to app code, resources, dependencies, or build configuration. For a documentation-only edit, check the affected instructions, commands, paths, and links against the project. If the edit changes a runnable procedure, exercise the changed part where feasible.

1. **Define success.** Turn the request into observable outcomes. Identify the starting state, the user action, the expected result, and at least one relevant failure or boundary case. Pick a neighboring feature that could regress.
2. **Build the exact revision under test.** From the project root, run the following command and inspect the results. Resolve build failures and investigate new lint findings.

   ```sh
   ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
   ```

3. **Select a physical phone whenever available.** Run `adb devices -l`, identify the intended authorized USB or wireless device, and use its current serial for every device command. If the target is ambiguous, ask which phone to use. Set `SERIAL` to the selected serial before running the commands below. Record the model, Android version, and relevant settings such as navigation mode. If no physical device is reachable, check the connection, run the available flows on an emulator, and identify the physical checks still pending.

   ```sh
   adb -s "$SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
   adb -s "$SERIAL" shell am start -W -n app.navi.android.debug/dev.navi.setup.SetupActivity
   ```

4. **Drive the feature yourself.** Start at its normal user-facing entry point. Exercise the requested flow, its relevant failure case, and the neighboring feature. Use Compose tests for setup, UI automation for labeled controls and cross-app flows, and ADB input for raw tap timing, holds, and dragging. Verify the actual outcome after each action. For example, open the floating menu over a nested Android Settings page, press Back, and check both that the menu disappears and that the same Settings page remains open.
5. **Run a Navi smoke check and the affected tests.** Check that setup opens and reports the correct state. With the service enabled, check the floating button over another app, its navigation, and menu dismissal. Use the [phone review and automated test commands](README.md#phone-review) for deeper coverage. Match tests to the change: for placement, drag and rotate; for a saved preference, reopen the app; for a permission-gated control, exercise both grant and denial. Inspect instrumentation output for failures, crashes, and skipped tests, including assumptions that skip opt-in cases.
6. **Restore the device and report results.** Use existing authorization for routine testing. Before a disruptive action on a personal phone, such as rebooting, clearing data, or changing TalkBack or system settings, confirm that the action is authorized. Capture affected state first. Restore it even if a test fails, remove temporary fixtures installed for the run, and verify the final state. In the handoff, give the build, device, flows exercised, pass/fail results, fixes, and anything still unverified.

## Bugs and unexpected behavior

Record each finding in the task report as soon as it is reproducible: build and device, starting state, shortest reproduction steps, expected result, observed result, and impact. Capture the smallest useful evidence, such as an assertion, a relevant logcat excerpt, or the foreground activity before and after an action. Keep unrelated personal screen content and device identifiers out of project records.

Determine whether the failure comes from Navi, the test harness, or the environment. Fix in-scope defects, add regression coverage when it catches the failure, rebuild, reinstall, and repeat the original reproduction and neighboring flow. Report unresolved issues with their evidence and verification limits. An emulator crash or a skipped test leaves that scenario unverified.

## Development history and approval

Use [DEVELOPMENT_HISTORY.md](DEVELOPMENT_HISTORY.md) as the chronological engineering record. Eligible entries cover significant features, fixes, architectural decisions, or development workflow changes and the user prompts that led to them. Exclude general inquiries, discussions, status questions, and routine test chatter.

After **each implementation**, report the verification results and ask: **“Would you like me to add this implementation and its corresponding development prompt to DEVELOPMENT_HISTORY.md?”** Wait for an explicit yes before editing the history. Silence or a declined entry leaves the file unchanged. Approval applies to that entry alone.

Timestamp each approved entry with the date and time of implementation or verification. Use 24-hour Manila time in the format `YYYY-MM-DD HH:mm Asia/Manila (UTC+08:00)` and label the event. For older work, use a recorded timestamp when available. If only the date is known, mark the time as unknown.

Once approved, append an entry identifying the relevant prompt in the user’s own words, the significant change, where and how it was tested, and any material issue, fix, or remaining limitation. Preserve the original 0.2.0 handoff as a historical milestone. Keep detailed reproduction evidence in the task report and carry only the findings needed to understand the implementation into the history.

## Suggested commit message

After every implementation, include one suggested commit message in the handoff. Put the message in its own fenced plain-text block so the user can paste it directly into a Git commit editor. Write a concise imperative subject. If several changes need explanation, add a blank line and a short body.

Before drafting the message, review `git status --short`, `git diff --cached`, `git diff`, and relevant untracked files. Replace the previous suggestion with one that covers all accumulated uncommitted changes, including earlier implementations still present in the working tree or index. Recheck after a commit or push. Drop changes already committed locally, even if the commit is awaiting a push, and carry forward any work still pending after a partial commit. If the working tree and index are clean, report that there is nothing to commit.

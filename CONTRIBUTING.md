# Contributing to UninstallGuard

Thanks for helping make UninstallGuard sharper, safer, and cleaner!

## Non-Negotiable Architecture Rules

Every pull request **must** preserve these guarantees:
1. **Zero `INTERNET` permission** — the app stays 100% offline forever.
2. **Zero external runtime dependencies** — test-only deps (`testImplementation`) are fine.
3. **Strict `android:packageNames` isolation** — do not remove `android:packageNames` or add user/launcher/`systemui` packages.
4. **No `getWindows()` / `flagRetrieveInteractiveWindows`** — only inspect the active focused system window.
5. **Pure decision logic** — keep matching rules inside `GuardDecisionEngine.java` (zero Android imports) and cover every change with unit tests in `GuardDecisionEngineTest.java`.

## Running Tests & Building

```bash
gradle testDebugUnitTest assembleDebug --no-daemon
```

## Submitting a Change

1. Fork the repo and create a focused branch.
2. Add or update JUnit tests for both **positive** (must block) and **negative** (must allow) cases.
3. Confirm `gradle testDebugUnitTest assembleDebug --no-daemon` passes locally or in GitHub Actions.
4. Open a pull request explaining **what** changed, **which** Android version / OEM layout it was tested on, and **why** it cannot cause false positives.

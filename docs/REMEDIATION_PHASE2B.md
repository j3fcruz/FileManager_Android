# Phase 2b remediation (branch `phase2b-remediation`, from b05ad24)

Source: `PatronHubDevsFileManager-Phase1-Audit-b05ad24.md`. Revalidated in code before each change.

| Finding | Change | Test | Result |
|---|---|---|---|
| S-04 fail-open lock | `LockPolicy` (core:security); `LockViewModel` unlocks only on `PinCheck.Ok`; `NotSet` shows a message | `LockPolicyTest` (2) | JVM harness PASS |
| N-02 vault key race | `synchronized(keyLock)` around key load/create in `PrivateVault` | `VaultConcurrentFirstUseTest` with a slowed cipher | PASS with fix; FAILS with the lock removed (mutation check) |
| N-04 share cache | `externalUri()` uses `cache/share/<uuid>/` and `StaleFiles.purge` (1 h) instead of deleting every earlier copy | none (Android `Context`/FileProvider; not JVM-testable) | NOT RUN |

Not changed (need approval or a networked/Android build): N-01 lockout clock (record format), S-02/S-03 vault key binding (key migration),
R-01 foreground service (permission + manifest), B-01/B-02 (need network), R-03 schema file (needs a build), B-06 signing guard (needs Gradle), N-03 relock gate (UI, untested).

Behavior note (S-04): if the lock flag is on but the PIN file is gone, the app now stays locked and says to clear app data, same as the existing unreadable-PIN case.
Rollback: `git revert` the commit; no data formats, permissions, IDs or schema changed.

# Security

- **Credentials**: SMB passwords are AES-256-GCM encrypted with a non-exportable Android Keystore key; the blob is
  bound to the profile id via AAD; stored in `noBackupFilesDir`; never in Room, logs or DataStore.
- **App PIN**: PBKDF2-HMAC-SHA256 (210k iterations), per-install salt, constant-time compare, persisted escalating
  lockout, record encrypted by the Keystore key. **Fails closed** if the record is unreadable.
  The lock gates the UI only; it does not encrypt files.
- **Private folder**: per-file key = HMAC(master, salt); master key wrapped by Keystore; AES-GCM in 64 KiB chunks with
  AAD = header ‖ chunk counter ‖ final flag → bit flips, reordering, truncation, header edits and trailing data are
  detected (`VaultIntegrityException`). Filenames are encrypted. Not claimed: protection against a rooted device
  with a live, unlocked app, or against loss of the Keystore key (data is then unrecoverable by design).
- **Archives**: Zip Slip/path traversal (both separators, drive letters, NUL, depth, length), entry-count, total-size,
  per-entry-size and ratio limits; no silent overwrite; partial outputs removed.
- **Previews**: HTML/SVG shown as inert text; APKs only parsed for metadata, never installed/run; text capped at 1 MB.
- **Backup**: `allowBackup=false`, extraction rules exclude everything.
- **Network**: cleartext disabled; SMB3 encryption requested (connection fails rather than downgrading); no SMB1.
- **Privacy**: no analytics, ads or tracking SDKs.

Known gaps: not independently reviewed; SMB path untested against real servers; the final-chunk-flag trial decrypt in
the vault costs one extra GCM attempt per chunk (acceptable, documented).

## Verification status (see TESTING.md for evidence)
| Control | Status |
|---|---|
| AES-GCM vault: tamper, truncation, reorder, header, trailing data, wrong key | **Tested** (JVM, software AES-GCM from the JDK; no homemade crypto) |
| PIN: lockout, persistence across restart, corrupt/foreign-key record fails closed, no plaintext | **Tested** (JVM) |
| Credential store: no plaintext on disk, tamper → null, blob-swap rejected by AAD | **Tested** (JVM) |
| Zip Slip (both separators, drive letters, NUL, depth, directory entries), bombs (ratio/total/entry/count), file-vs-dir conflict, malformed/truncated | **Tested** (JVM) |
| Copy integrity (checksum), failed overwrite keeps original, move never deletes source after failed copy, temp-file cleanup | **Tested** with fault injection |
| Path traversal in rename/create names | **Tested** |
| Android Keystore key non-exportability / hardware backing | **Untested** — `KeystoreSecretCipher` uses standard `KeyGenParameterSpec` (AES-256-GCM, randomized IV); needs a device |
| Biometric failure handling | **Untested** — by design unlock happens only in `onAuthenticationSucceeded`; failures leave the PIN screen |
| SAF permission revocation | **Untested** — grants listed via `persistedUriPermissions`; revoked/removed volumes should surface as list errors |
| SMB encryption / auth | **Untested** against a server |

Vulnerabilities found by testing: none in the security guards themselves; two functional/data-integrity bugs (ZIP create, vault export) were found and fixed.
Residual design notes: PIN record could be rolled back by an attacker with file access (out of threat model); if app lock is enabled but the PIN record is *missing*, `LockViewModel` unlocks (invalid state, unreachable via UI) — consider failing closed.

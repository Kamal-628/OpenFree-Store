# Release Signing Guide — OpenFree Store

Starting with **`v1.4.2` (`versionCode = 7`)**, OpenFree Store CI publishes a **release-signed APK** (`assembleRelease`, non-debuggable) signed with one permanent **RSA 4096** PKCS12 keystore stored strictly in GitHub Actions secrets.

## Public Signing Certificate Fingerprint (Safe to Share)

- **Key algorithm:** RSA 4096-bit (PKCS12)
- **Alias:** `openfree-release`
- **Validity:** `2026-12-31` to `2054-05-18` (10,000 days)
- **SHA-256 certificate fingerprint:**
  ```
  44:43:26:A2:D9:D3:C2:EF:30:2F:50:A7:2B:5D:0D:A9:00:4C:88:81:D6:DF:E8:B6:95:8C:AF:ED:44:0D:6C:9B
  ```

Anyone can verify a downloaded APK matches this fingerprint:

```bash
apksigner verify --print-certs OpenFree-Store-v1.5.0.apk
```
*(The same permanent key signs `v1.4.2`, `v1.5.0`, and all future releases; CI fails loudly instead of falling back to debug signing if secrets are missing.)*

## Why Earlier Versions Caused `PACKAGE CONFLICT`

Before `v1.4.2`, CI built debug APKs (`assembleDebug`). Every fresh GitHub Actions runner generates a different ephemeral `~/.android/debug.keystore`, so updating one CI build over another failed with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (`PACKAGE CONFLICT`).

### One-Time User Migration (`v1.4.0` / `v1.4.1` → `v1.4.2+`)

1. Optional: open **Settings → Backup & restore** and export your favorites/settings JSON.
2. Uninstall the old debug-signed OpenFree Store **once**.
3. Install the new release-signed `OpenFree-Store-v1.4.2.apk`.
4. Optional: restore your backup JSON.

From `v1.4.2` onward, every future release uses the same permanent key so in-app updates install directly over the old version without uninstalling.

## GitHub Actions Secrets Used

No keystore file or password is ever committed to git (`.gitignore` excludes `*.jks`, `*.keystore`, and `keystore.properties`). CI reads these 4 secrets, decodes the keystore to `$RUNNER_TEMP/openfree-release.jks`, runs `assembleRelease`, verifies the APK with `apksigner`, and deletes the temp keystore in an `if: always()` step:

- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

Local/offline builds without these environment variables still work (falling back to debug signing for development only).

## Critical Backup Warning (Honest Custody Notice)

> **GitHub Actions secrets are write-only.** You **cannot** download a keystore back out of GitHub Secrets.
>
> Because the initial `v1.4.2` keystore was generated inside an automated VM and uploaded directly to GitHub Secrets (with the temporary VM copy immediately deleted), **Kamal does not have an offline backup copy of this key**. If those GitHub Secrets are ever accidentally deleted or overwritten, future updates could not be signed with the same key and users would need to uninstall + reinstall once more.

### Recommended: Generate & Back Up Your Own Keystore Locally (Full Custody)

If you want guaranteed personal offline custody (stored safely in your password manager + encrypted offline backup):

1. On your own computer (never in chat, issues, git, or release assets), generate a keystore:
   ```bash
   keytool -genkeypair -v -storetype PKCS12 \
     -keystore openfree-release.jks \
     -alias openfree-release \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. **Back up immediately** in two private places (e.g., Bitwarden/KeePassXC + encrypted USB/offline drive).
3. Base64-encode the file locally:
   - Linux: `base64 -w 0 openfree-release.jks`
   - macOS: `base64 -i openfree-release.jks | tr -d '\n'`
   - Windows (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("openfree-release.jks"))`
4. Update the 4 secrets in **GitHub → Repo Settings → Secrets and variables → Actions** (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) or via `gh secret set`.
5. Update the public SHA-256 fingerprint in this file and in `README.md`.
6. **Important:** Rotating to a new keystore requires existing users to uninstall + reinstall **once** (because Android rejects updates signed by a different key). If you want your own backed-up key, doing it early — before wide distribution — minimizes impact.

## Never Do This

- Never commit `*.jks`, `*.keystore`, or `keystore.properties` to git.
- Never paste keystore files or passwords into AI chat, GitHub Issues, PRs, or Release assets.
- Never delete the GitHub Secrets without first holding an offline backup.

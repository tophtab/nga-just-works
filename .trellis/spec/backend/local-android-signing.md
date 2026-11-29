# Local Android Signing

## 1. Scope / Trigger

Use this contract when the maintainer requests a local signed APK or an update
that preserves the installed application's data. The authorization and Windows
ADB rules in [Android Quality and Instrumentation](./android-quality-guidelines.md)
still apply; discovering a key does not authorize building or operating a device.

## Delivery Artifact Runtime Gate

Build success and a non-minified Debug run do not validate a minified delivery
APK. Before sending a locally signed update, install and cold-launch the exact
final SHA-256 artifact on the explicitly authorized target. Never silently
replace an existing production-ID install; obtain permission and back up its
APK first. Preserve application data.

- Resolve the real enabled launcher alias, then verify at least three COLD
  launches, visible home UI, delayed PID survival, and no fatal exception for
  each new PID. Exercise settings, return, and primary navigation.
- Pull the installed base APK back and require its hash to match the file sent.
- Legacy reflection consumers require explicit R8 full-mode metadata: Room
  database implementations and ARouter providers need their public no-argument
  constructors; Retrofit's generic return types need the upstream keep rules.
  Keep those rules with the owning module. Do not clear databases, swallow
  initialization failures, or disable minification to hide a missing contract.
- When API29-32, OEM transitions, or live forum access have not been exercised,
  preserve that boundary instead of calling the entire application verified.

## 2. Signatures

The maintainer's WSL signing configuration was verified on 2026-09-06:

```text
Directory:   /home/toph/.config/nga-just-works/signing/
Keystore:    nga-just-works-release.p12
Credentials: credentials.env
Format:      PKCS#12, private-key entry
File modes:  0600 for both files
```

`credentials.env` defines the four existing Gradle inputs:

```text
ANDROID_SIGNING_STORE_FILE
ANDROID_SIGNING_STORE_PASSWORD
ANDROID_SIGNING_KEY_ALIAS
ANDROID_SIGNING_KEY_PASSWORD
```

The public signing-certificate SHA-256 fingerprint is:

```text
e944475ac92ee7ab99c1da790dc1bbda4332db1c3c332033f32693cc9b53993c
```

Compare fingerprints after removing separators and normalizing letter case.
This certificate fingerprint is public verification metadata, not a private key.

The maintainer also stores the same keystore and credential file in
[tophtab/signing](https://github.com/tophtab/signing), a separate private
repository whose default branch is `main`. The former name,
`tophtab/nga-just-works-signing`, still redirects there, but use the current
name. Each project has its own subdirectory:

```text
nga-just-works/nga-just-works-release.p12
nga-just-works/credentials.env
```

Its visibility, a fresh remote clone, file equality, and the cloned private-key
entry were verified on 2026-09-06; the repository name, `main` default branch,
and `nga-just-works/` layout were re-verified on 2026-10-24.

## 3. Contracts

- Check this known directory and its `.p12` file before concluding that local
  signing is unavailable. An unset process environment or a search limited to
  `*.jks` / `*.keystore` is insufficient evidence.
- Load the credentials privately into the build process environment. Do not
  print their values, enable shell tracing, put passwords into literal command
  arguments, or copy signing material into the public application's worktree.
- The `credentials.env` stored in `tophtab/signing` still points
  `ANDROID_SIGNING_STORE_FILE` at the maintainer's local absolute path. When
  that local file exists, sourcing the file is enough. When loading the material
  from a checkout elsewhere, override only the store path after sourcing:

  ```bash
  set +x
  set -a
  . ./nga-just-works/credentials.env
  set +a
  export ANDROID_SIGNING_STORE_FILE="$PWD/nga-just-works/nga-just-works-release.p12"
  ```

- A data-preserving update uses the production applicationId
  `com.github.tophtab.ngajustworks` and the original signing certificate. The
  ordinary `debug` variant has a `.debug` suffix and a different signing key.
  Use the existing `preview` variant for an explicitly requested signed,
  debuggable local APK.
- Set `CI_VERSION_NAME` and `CI_VERSION_CODE` together. Derive the code with
  `scripts/derive_android_version_code.py` and choose an upgrade above the
  installed version. The unconfigured local fallback `4.5.0` / `4050` is not an
  upgrade for current releases. A local-only `X.Y.Z-debug.N` label may use the
  derived build slot for `N`; published builds retain the workflow's run number.
- Do not commit the keystore, `credentials.env`, or a base64 copy to this
  public repository, Releases, or ordinary Actions artifacts. Record only
  paths, environment-variable names, and public certificate metadata.
- The separately authorized private signing repository may contain both
  original signing files. Verify its owner and private visibility before an
  upload. The application's CI continues to use its existing GitHub Actions
  signing Secrets.

## 4. Validation & Error Matrix

| Condition | Required behavior |
| --- | --- |
| Signing variables are unset | Inspect the known local credential file before declaring the key missing |
| The configured store path does not exist | Report the local configuration error before starting the build |
| Store/key password is invalid or the private-key entry is absent | Stop signing and report the failing stage without disclosing credentials |
| Certificate differs from the recorded or installed signer | Stop the update; do not uninstall or clear the installed app to work around it |
| Built APK has a `.debug` suffix or would downgrade the app | Correct the variant/version before installation |
| The signing repository is not confirmed private and owned by `tophtab` | Do not upload signing material |

## 5. Good / Base / Bad Cases

- **Good:** the local key opens successfully, its certificate matches the
  installed app, and the signed preview updates that app while retaining data.
- **Base:** the local certificate is verified, but a build or device operation
  has not been requested. Stop after the authorized checks.
- **Bad:** assume the key is unavailable after checking only environment
  variables, or install the ordinary `.debug` variant expecting an in-place update.

## 6. Tests Required

- When verifying local signing material, validate the store password
  and private-key entry with `keytool`, then compare the public certificate.
- After uploading to the private signing repository, clone the remote into a
  separate directory, compare both files with the originals, and verify the
  cloned keystore's private-key entry and public certificate.
- For an explicitly requested build, `assemblePreview` must successfully use
  the configured private-key password. Verify the resulting APK with
  `apksigner verify --print-certs` and inspect its applicationId, version,
  minSdk/targetSdk, and debuggable flag before installation.
- Only after explicit device authorization, compare the actual installed APK's
  certificate, install with the exact serial and Windows ADB using
  `install --no-streaming -r -t`, and verify the installed version. The app ID,
  data directory, and first-install time must remain unchanged for an update.
- Documentation-only changes need link/content/whitespace checks, not a new
  APK build, device operation, or Trellis runtime test.

## 7. Wrong vs Correct

### Wrong

```bash
# Signing material must stay outside the public application repository.
git add credentials.env nga-just-works-release.p12
```

### Correct

Read the verified, owner-controlled configuration outside the repository and
print only public certificate metadata:

```bash
set -euo pipefail
set +x
set -a
. "$HOME/.config/nga-just-works/signing/credentials.env"
set +a
test -f "$ANDROID_SIGNING_STORE_FILE"
keytool -J-Duser.language=en -J-Duser.country=US \
  -list -v -storetype PKCS12 \
  -keystore "$ANDROID_SIGNING_STORE_FILE" \
  -storepass:env ANDROID_SIGNING_STORE_PASSWORD \
  -alias "$ANDROID_SIGNING_KEY_ALIAS" |
  sed -n 's/^[[:space:]]*SHA256: /SHA256: /p'
```

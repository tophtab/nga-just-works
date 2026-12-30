# AGENTS.md

Repository guidance and local verification commands for `tophtab/nga-just-works`.

See [`CLAUDE.md`](CLAUDE.md) for engineering guidelines, Kotlin/Compose architecture rules, and testing conventions.

## Local Verification Commands

These commands match the exact checks executed by [`.github/workflows/ci.yml`](.github/workflows/ci.yml) on every pull request targeting `main` and every push to `main`.

### 1. Android Unit Tests & Debug Build

- **Prerequisites**:
  - **JDK 21** (required for unit tests because Miuix publishes Java 21 bytecode; set `JAVA_HOME` to a JDK 21 installation).
  - **Android SDK** (`ANDROID_HOME`) with `platform-tools`, `platforms;android-37.2`, and `build-tools;36.0.0`.
- **Command**:
  ```bash
  ./gradlew testDebugUnitTest :nga_phone_base_3.0:assembleDebug :nga_phone_base_3.0:compileDebugAndroidTestKotlin --no-daemon
  ```
- **Repository resolution note**: When `CI=true` is set (as in GitHub Actions), `build.gradle` resolves canonical Google and Maven Central repositories before Aliyun mirrors. Leave `CI` unset locally if you want Aliyun mirrors first.

### 2. Python Release Scripts Tests (`scripts/`)

```bash
python3 -m unittest discover -s scripts -p "test_*.py" -v
```

### 3. Appearance Stats Tests (`tools/appearance-stats/`)

- **Python tests**:
  ```bash
  python3 -m unittest discover -s tools/appearance-stats -p "test_*.py" -v
  ```
- **Node 26+ syntax check and tests** (requires Node `>=26` per `tools/appearance-stats/package.json`):
  ```bash
  cd tools/appearance-stats
  npm run check
  npm test
  ```

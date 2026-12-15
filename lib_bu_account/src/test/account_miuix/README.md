# Settings/account preview-2 regression boundary

Run from the repository root:

```sh
PYTHONDONTWRITEBYTECODE=1 python3 lib_bu_account/src/test/account_miuix/run_offline.py
PYTHONDONTWRITEBYTECODE=1 python3 lib_bu_account/src/test/account_miuix/compile_ui.py
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  PYTHONDONTWRITEBYTECODE=1 python3 nga_phone_base_3.0/src/test/settings_miuix/run_offline.py --compile-surface
```

The account runner executes the production `AccountRemovalSession` and
`LoginConfirmationSession` with cached JDK 17/JUnit 4.13.2, then runs source-wiring checks.
Cases cover current-index resolution after account removal/reordering, replacement sessions
with the same UID, empty snapshots, repeated/late confirmations, cancellation and JavaScript
callback reentry. No account database or network request is created.

`compile_ui.py` type-checks the actual account Fragment, Miuix account page, login Activity and
login model against cached Kotlin 2.4.21, Compose 1.13.0-rc01 and Miuix 0.9.5-rc01. Existing
project jars resolve unchanged owners; resource-name fixtures come only from this library's
trusted XML. This does not prove Android rendering, FragmentManager dispatch or lifecycle
scheduling. The settings runner separately executes its existing real draft/domain tests,
Compose request-state probe and rc01 surface type-check.

Production changes are limited to the Miuix settings surface rounding/color/input contract,
Miuix account deletion confirmation, and the login WebView's Miuix JavaScript confirmation.
Classic settings/account UI, login cookies/form, original preference/domain owners and shared
confirmation components are retained. The login WebView loads once per View instance, not
on popup/progress recomposition. Gradle, APK/device acceptance and visual frames belong to
the parent integration verification.

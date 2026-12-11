# Tiranga Pay APK update/signing setup

The Android project builds two separate APKs:
- **User:** `TirangaPay-user-release-...apk` → `https://tirangapayroyalhub.web.app/user/`
- **Admin:** `TirangaPay-admin-release-...apk` → `https://tirangapayroyalhub.web.app/admin/`

The same release signing key must be used on every build. This is the important part that allows a new APK to install as an **update over the existing APK** instead of asking you to delete the old APK.

## One-time GitHub setup

In **GitHub → Settings → Secrets and variables → Actions**, add these repository secrets:

- `RAVANPAY_KEYSTORE_BASE64`
- `RAVANPAY_KEYSTORE_PASSWORD`
- `RAVANPAY_KEY_ALIAS`
- `RAVANPAY_KEY_PASSWORD`

Generate one release keystore on a trusted computer and keep it private. Convert that keystore to Base64 and put the Base64 text in `RAVANPAY_KEYSTORE_BASE64`. Do not commit the keystore or passwords to GitHub.

After this one-time setup, every push to `main` builds both APKs with an incremented version code. Download the User or Admin APK from the GitHub Actions run and install it over the previous APK; the package name and signing key stay the same, so the old app is updated rather than deleted.

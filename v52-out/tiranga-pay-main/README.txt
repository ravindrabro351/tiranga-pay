TIRANGA PAY — COMPLETE GITHUB/FIREBASE PACKAGE

This package contains the Tiranga Pay User Panel, Admin Panel, Firebase Realtime Database rules, existing Cloud Functions, and GitHub Pages deployment workflow.

IMPORTANT: The supplied Firebase Web configuration for project `tirangapayroyalhub` is already present in both HTML panels. No old Tiranga Pay Firebase project is used by these panels.

UPLOAD: Upload the contents of this folder into a GitHub repository root and enable GitHub Pages → GitHub Actions.

USER PANEL: user/index.html
ADMIN PANEL: admin/index.html
DATABASE RULES: database.rules.json
CLOUD FUNCTIONS: functions/
GITHUB WORKFLOW: .github/workflows/deploy-pages.yml

The Admin UID must be configured in Realtime Database as admins/<UID> = true.

Do not store passwords, OTPs, ATM PINs, UPI PINs or CVVs.


ANDROID APKs:
The Android project builds separate signed User and Admin APKs. GitHub Actions builds both on every main-branch push. Configure the four signing secrets described in SIGNING-SETUP.md once; the same signing key is then reused so future APKs install as updates instead of requiring the old APK to be deleted.

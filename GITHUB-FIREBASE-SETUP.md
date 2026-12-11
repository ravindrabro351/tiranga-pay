# Tiranga Pay — GitHub + Firebase Setup

## 1. GitHub
1. Create a new repository named `tiranga-pay`.
2. Upload the contents of this folder to the repository root (not the ZIP file itself).
3. Commit to the `main` branch.
4. In GitHub: Settings → Pages → Source: **GitHub Actions**.
5. The workflow in `.github/workflows/deploy-pages.yml` publishes the User and Admin panels.

## 2. Firebase
The HTML panels already contain the supplied `tirangapayroyalhub` Web App configuration and use the Realtime Database at `tirangapayroyalhub-default-rtdb`.

Before production use, review and publish `database.rules.json` in Firebase Realtime Database Rules. The Admin UID must exist under:

`admins/<ADMIN_UID> = true`

Authentication providers can remain enabled as configured in the Firebase Console.

## 3. Cloud Functions
The `functions/` folder contains the existing server-side referral notification/activation logic. Deploy it from a machine with Firebase CLI access using the `tirangapayroyalhub` project.

## 4. URLs
After GitHub Pages is enabled:
- User: `/user/`
- Admin: `/admin/`

The root page links to both.

## Important security
Never collect or store banking authentication secrets such as passwords, OTPs, ATM PINs, UPI PINs, or CVVs. The account-management UI is designed around normal account/card metadata and transaction records.

Tiranga Pay - automatic fund bonus

Use the top-level tiranga-pay-main folder (the one containing this bonus-checks directory).
Do not deploy an archived v*-out project. Back up current production rules and compare
them to database.rules.json before publishing. Test against a staging database first.

Local checks from project root (Node 20+)
  node bonus-checks/test.cjs
This runs a JavaScript simulation with synthetic snapshots, not the Firebase rules engine.

Deployment to the project's configured sites and Realtime Database
  firebase deploy --only database
  firebase deploy --only hosting:main,hosting:admin-portal
No Cloudflare Claim Worker URL or new Cloud Function required. A hosting-only
deployment cannot authorize the new atomic write. Refresh the user app after deploy.

Verify on staging
1. Set a Stock bonus of 3999. Use a test user and a matching test payment.
2. A verified active Stock fund should add 3999 to balance and withdrawableBalance,
   create fundBonuses/stock, transactions/<uid>/fund-bonus-stock and an activity.
3. Reopen on two devices. Check for one bonus and one ledger entry.
4. Confirm pending payments and rejected UTRs do not credit. Test manual activation.
5. Verify a five-fund bundle credits eligible funds once and the configured All bonus.

The app checks again when signed in and online. Backfill requires a matching verified
payment and bank record, active fund, current plan price including override and penalty,
and a configured reward. Current bonus settings apply. A mismatched historical fee,
missing bank proof or partial ledger needs admin review. Check records before any
manual correction. Do not ask the customer to pay again for a bonus.
The old global bonus client write was retired. Admin manual activation is retained.
Legacy project folders and backend source are excluded from main hosting.

Important: the existing SMS gateway rules allow anonymous Firebase sessions to create
bank records. The checks here match those database records, not an independent bank
confirmation. Restrict gateway ingestion to trusted devices or a verified server before
enabling real-money withdrawals. No production database, payment or deployment was used.

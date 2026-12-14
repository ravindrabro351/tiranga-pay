# Tiranga Pay — Trusted Fund Bonus Worker (Cloudflare Free Plan)

1. Zero billing / no credit card required on Cloudflare Workers Free Plan (100,000 requests/day).
2. Keep Firebase Spark Free Plan untouched (`tirangapayroyalhub`).
3. Never commit or upload your Firebase Service Account JSON file into any public ZIP or GitHub repo.

## Deploy from Termux

```bash
cd ~/tirangapayroyalhub-work/trusted-bonus-backend
npx wrangler login
npx wrangler secret put FIREBASE_SERVICE_ACCOUNT_JSON
npx wrangler deploy
```

4. After `wrangler deploy` prints your worker URL (e.g. `https://tiranga-pay-bonus-worker.<your-subdomain>.workers.dev`),
   save it in Admin Panel (`settings/bonusClaimApiUrl`) or set it in Realtime Database at `/settings/bonusClaimApiUrl`.

# SetPlay Kickoff Live Edge Aggregator (Cloudflare Workers)

Zero-dependency Cloudflare Worker engineered for Cloudflare's **$0/month Free Plan** (100K requests/day, 5 cron triggers, 100K KV reads/day, 1K KV writes/day).

A `*/2` cron trigger aggregates live matches across ESPN keyless, Football-Data, and UTC-budget-capped API-Football (`<= 85 req/day`), writing `live:v1` and `health:v1` to optional `KICKOFF_KV` so `GET /v1/live` and `GET /v1/health` serve clients with `ETag`/`304` and **zero per-client upstream API calls**. Without `KICKOFF_KV` bound, the Worker automatically falls back to `caches.default` + last-good non-empty stale protection.

## $0 Free-Tier Deployment (4 Steps)

1. **Create the optional KV namespace & bind it in `wrangler.toml`:**
   ```bash
   cd cloudflare-worker
   npx wrangler login
   npx wrangler kv namespace create KICKOFF_KV
   ```
   Uncomment the `[[kv_namespaces]]` block in `wrangler.toml` and paste the returned `id` (or skip this step to deploy in `caches.default`-only mode).

2. **Store optional upstream API keys as encrypted Worker secrets (never commit raw keys):**
   ```bash
   npx wrangler secret put API_FOOTBALL_KEY
   npx wrangler secret put FOOTBALL_DATA_KEY
   ```
   Both secrets are optional — keyless ESPN public live feeds keep `live.json` online even if keyed providers are unconfigured or suspended.

3. **Deploy the Worker & `*/2` cron trigger:**
   ```bash
   npx wrangler deploy
   ```
   Verify readiness at `https://setplay-kickoff-edge.<your-subdomain>.workers.dev/v1/health`.

4. **Set `SETPLAY_KICKOFF_EDGE_URL` in GitHub Actions Variables:**
   In your GitHub repository → **Settings → Secrets and variables → Actions → Variables**, add:
   - Name: `SETPLAY_KICKOFF_EDGE_URL`
   - Value: `https://setplay-kickoff-edge.<your-subdomain>.workers.dev`

   (For local builds, you can also set `SETPLAY_KICKOFF_EDGE_URL=` in `gradle.properties`, or leave it blank to use static schedule + direct multi-provider fallback.)

# Zager Project Rules

## Releases
- Every time a new Zager version is built, publish or update its files at `https://github.com/dsalmira/zager-app/releases` following the `zager-release` skill (`V<versionName>`, `Zager-v<versionName>.apk`, optional `Zager-iOS-v<versionName>.ipa`).

## Cloudflare Worker (`cloudflare-worker/`)
- On Windows PowerShell, invoke `npx.cmd` instead of `npx` (execution policy blocks `npx.ps1`).
- Always pass `updated_at` when inserting/replacing rows in `server_config` (`updated_at INTEGER NOT NULL`), otherwise `initSchema()` fails silently and re-runs on every Durable Object cold start.
- Keep `this.schemaReady` guarding `_handleFetch`, `alarm`, and `webSocketMessage` so quota failures during cold start retry migration safely after quota reset.
- Whenever marking a DM row `READ` in `message_meta`, also update `messages.is_read = 1` (used by partial index `idx_msg_unread`).
- Check `GET /api/admin/sql-stats` (admin Bearer token) to diagnose `rows_read` hotspots.

## Merging Archives
- Never extract `Zager.zip` blindly over `Downloads\Zager`; compare SHA-256 hashes separately for `app/` and `cloudflare-worker/src/` first to avoid overwriting newer backend fixes or newer Android code.

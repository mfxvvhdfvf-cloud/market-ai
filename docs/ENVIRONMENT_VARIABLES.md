# MARKET AI — Environment variables

Never commit real credentials. Set secrets in Render's Environment dashboard or the relevant provider's secret store. `.env.example` contains placeholders only.

## Required for production API

| Variable | Purpose | Production guidance |
|---|---|---|
| `APP_ENV` | Runtime mode | `production` |
| `DATABASE_URL` | PostgreSQL connection | Use Render's internal connection string from the managed database; do not paste it into Git. |
| `JWT_SECRET` | Signs access/reset tokens | Generate a unique random secret (at least 32 characters); Render Blueprint generates this automatically. |
| `WEB_BASE_URL` | Frontend URL used in password-reset links | Set to the deployed HTTPS web URL. |
| `CORS_ORIGINS` | Allowed browser origins | Exact deployed web origin(s), comma-separated. |
| `ADMIN_EMAILS` | Administrator allowlist | Exact admin email addresses, comma-separated. |

## Optional integrations

| Variable | Purpose |
|---|---|
| `AI_API_KEY` | Secret API key for the compatible AI provider |
| `AI_BASE_URL` | Provider API base URL |
| `AI_MODEL` | Model identifier enabled for the account |
| `SMTP_HOST`, `SMTP_PORT` | Outbound email server and port |
| `SMTP_USERNAME`, `SMTP_PASSWORD` | SMTP authentication (password is secret) |
| `SMTP_FROM_EMAIL` | Verified sender address |
| `SMTP_USE_TLS` | Enable SMTP TLS (`true`/`false`) |
| `REDIS_URL` | Optional Redis-compatible service, only if queue/cache features are enabled |
| `PAYMENT_PROVIDER`, `PAYMENT_API_KEY`, `PAYMENT_WEBHOOK_SECRET` | Reserved for payment integration; do not enable until provider onboarding and webhook verification are implemented. |
| `META_CLIENT_ID`, `META_REDIRECT_URI` | Meta OAuth app configuration |
| `GOOGLE_CLIENT_ID`, `GOOGLE_REDIRECT_URI` | Google OAuth app configuration |
| `TIKTOK_CLIENT_KEY`, `TIKTOK_REDIRECT_URI` | TikTok OAuth app configuration |
| `LINKEDIN_CLIENT_ID`, `LINKEDIN_REDIRECT_URI` | LinkedIn OAuth app configuration |

Social OAuth and payment settings are placeholders in this codebase; credentials alone do not complete those integrations.

## Web build

| Variable | Purpose |
|---|---|
| `NEXT_PUBLIC_API_BASE_URL` | Public API URL embedded into the Next.js browser bundle; set before the Render build. |

## Android build

| Variable/property | Purpose |
|---|---|
| `API_BASE_URL` Gradle property | Backend HTTPS URL embedded in the Android app; default points to the MARKET AI API host. |

## Optional signed Android release

Configure GitHub Actions repository secrets only after creating and safely backing up your own signing key:

- `MARKET_AI_KEYSTORE_BASE64`
- `MARKET_AI_KEYSTORE_PASSWORD`
- `MARKET_AI_KEY_ALIAS`
- `MARKET_AI_KEY_PASSWORD`

Set repository variable `MARKET_AI_RELEASE_ENABLED=true` to enable the signed Release job. Until then, pushes build a Debug APK automatically. Never commit the keystore or its passwords.

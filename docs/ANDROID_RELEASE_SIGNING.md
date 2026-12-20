# MARKET AI Android Release signing

The release build is configured to use a private keystore supplied through environment variables. Never commit the keystore, passwords, or base64 keystore contents.

## Create the signing key (on a trusted machine)

Run once and keep the resulting file in a secure backup. Use a unique strong password and do not send the keystore or passwords in chat.

```bash
keytool -genkeypair -v -keystore market-ai-release.jks -keyalg RSA -keysize 4096 -validity 10000 -alias market-ai
```

## Local signed build

Set these variables in your shell (values stay local):

```bash
export MARKET_AI_KEYSTORE_PATH="$HOME/secure/market-ai-release.jks"
export MARKET_AI_KEYSTORE_PASSWORD='YOUR_STORE_PASSWORD'
export MARKET_AI_KEY_ALIAS='market-ai'
export MARKET_AI_KEY_PASSWORD='YOUR_KEY_PASSWORD'
cd android
# Install Gradle 8.10.2 and Android SDK Platform 35 / Build Tools 35 first.
gradle --no-daemon :app:assembleRelease
```

Output: `android/app/build/outputs/apk/release/app-release.apk`.

## GitHub Actions signing secrets

Add the following repository Actions secrets. `MARKET_AI_KEYSTORE_BASE64` is the base64 encoding of the JKS file (`base64 -w 0 market-ai-release.jks` on Linux); the remaining values are the store password, alias, and key password.

- `MARKET_AI_KEYSTORE_BASE64`
- `MARKET_AI_KEYSTORE_PASSWORD`
- `MARKET_AI_KEY_ALIAS`
- `MARKET_AI_KEY_PASSWORD`

Then run **Actions → Android Release APK → Run workflow**. The workflow verifies the APK signature before publishing it as an artifact. It never prints secret values.

## Notes

- Keep the same keystore for all future updates; losing it can prevent updates over an existing installation.
- The configured API base URL defaults to a placeholder until a real HTTPS backend URL is supplied at build time using `-PAPI_BASE_URL=https://.../`.
- This project source does not currently demonstrate a complete Android login/AI workflow. A successful APK build would prove packaging and installation, not that every backend integration is live.

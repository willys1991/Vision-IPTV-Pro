# Vision IPTV Pro

Independent Android TV IPTV player. Development prototype; use authorized IPTV sources.

## Permanent Android signing

The GitHub Actions workflow can create a release APK signed with the same private key on every build. Add these repository **Actions secrets** under Settings → Secrets and variables → Actions:

- `VISION_KEYSTORE_BASE64`
- `VISION_STORE_PASSWORD`
- `VISION_KEY_ALIAS`
- `VISION_KEY_PASSWORD`

The signing keystore and secret values must stay out of the repository. The workflow increments `versionCode` for each run, so a later release can update an earlier release-signed install. Keep a second offline backup of the keystore: losing it prevents future APKs from updating installations signed with that key.

The package ID is `com.vision.iptv` and must remain unchanged for in-place updates. A debug-signed APK may need to be removed once before installing the first permanent release-signed build.

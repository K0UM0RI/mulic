# Google Drive Sync Setup for Mulic (Android)

Mulic's Phase 5 custom listening stats sync uses Google Drive's hidden **App Data Folder** (`drive.appdata` non-sensitive scope) via native Android Google sign-in (`play-services-auth` / Credential Manager).
No `google-services.json`, API keys, or client secrets are stored inside the repository or release APKs — Android authenticates using your package name (`com.koumori.mulic`) and signing certificate **SHA-1**.

---

## Step 1: Print Your Debug & Release SHA-1 Fingerprints

Run the helper script from the Mulic repo root:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\mulic_oauth_sha1.ps1
```

It reads `%USERPROFILE%\.android\debug.keystore` and (when configured) `androidApp\key.properties`, printing **only** `SHA1` and `SHA256` fingerprints (never passwords or secrets).

---

## Step 2: Enable the Google Drive API

1. Open [Google Cloud Console](https://console.cloud.google.com/).
2. Create a project (e.g., `Mulic Stats Sync`) or reuse an existing project.
3. Go to **APIs & Services → Library**.
4. Search for **Google Drive API** and click **Enable**.

---

## Step 3: Configure the OAuth Consent Screen

1. Go to **Google Auth Platform → Branding / Consent Screen**.
2. Choose **External** user type.
3. Fill in:
   - App name: `Mulic`
   - User support email & developer contact email: your email
4. Under **Scopes** (Data Access), add the single **non-sensitive** scope:
   - `https://www.googleapis.com/auth/drive.appdata`
5. Under **Test users**, add every Google account you plan to use while in **Testing** mode.

---

## Step 4: Create Android OAuth 2.0 Client IDs

Go to **APIs & Services → Credentials → Create Credentials → OAuth client ID → Android**, and create:

1. **Mulic Android (Debug)**
   - Package name: `com.koumori.mulic.debug`
   - SHA-1 certificate fingerprint: paste the **Debug** `SHA1` from Step 1.
2. **Mulic Android (Release)**
   - Package name: `com.koumori.mulic`
   - SHA-1 certificate fingerprint: paste the **Release** `SHA1` from Step 1.

Wait ~2 minutes for Google's servers to propagate. No changes to your APK code or embedded secrets are needed.

---

## Step 5: Connect Inside Mulic (Phase 5)

Once Phase 5 is implemented, open **Settings → Stats Sync**, tap **Connect Google Drive**, and pick your Android Google account with one tap.
*(Note: YouTube Music's own InnerTube API login still requires its one-time WebView session because Google does not issue `music.youtube.com` cookies through Android's native account picker.)*

### Troubleshooting
- **Sign-in error code `10` (`DEVELOPER_ERROR`):** Package name (`com.koumori.mulic` vs. `com.koumori.mulic.debug`) or SHA-1 doesn't match the Android OAuth client.
- **Access blocked / not verified:** Confirm your Google account is listed under **Test users**.
- **Keep signing files private:** Never commit `*.jks`, `*.keystore`, or `key.properties`.

# Google Drive Sync & Backup Setup for Mulic (Android & Windows Desktop)

Mulic syncs listening stats (`mulic_stats_v1.json`) and full database/settings backups (`mulic_backup_latest.zip`) privately in Google Drive's hidden **App Data Folder** (`drive.appdata` non-sensitive scope).

- **Android** authenticates via native Google sign-in (`play-services-auth`) using package name (`com.koumori.mulic`) and signing certificate **SHA-1** — zero embedded secrets.
- **Windows Desktop** authenticates via a loopback OAuth 2.0 + PKCE browser flow using a **Desktop app** OAuth client injected at build time via GitHub Actions secrets (`MULIC_DRIVE_DESKTOP_CLIENT_ID`, `MULIC_DRIVE_DESKTOP_CLIENT_SECRET`). The refresh token is encrypted at rest using Windows DPAPI.

---

## Step 1: Print Your Android Debug & Release SHA-1 Fingerprints

```powershell
powershell -ExecutionPolicy Bypass -File scripts\mulic_oauth_sha1.ps1
```

---

## Step 2: Enable the Google Drive API

1. Open [Google Cloud Console](https://console.cloud.google.com/).
2. Create or select your project (e.g., `Mulic Stats Sync`).
3. Go to **APIs & Services → Library**, search for **Google Drive API**, and click **Enable**.

---

## Step 3: Configure the OAuth Consent Screen

1. Go to **Google Auth Platform → Branding / Consent Screen**.
2. Choose **External**, fill in App name `Mulic`, and your support/developer email.
3. Under **Data Access (Scopes)**, add the single **non-sensitive** scope:
   - `https://www.googleapis.com/auth/drive.appdata`
4. While in **Testing** mode, add every Google account under **Test users** (or publish to **In production**).

---

## Step 4: Create OAuth 2.0 Client IDs

Under **APIs & Services → Credentials → Create Credentials → OAuth client ID**:

1. **Android (Debug):** package `com.koumori.mulic.debug` + Debug SHA-1.
2. **Android (Release):** package `com.koumori.mulic` + Release SHA-1.
3. **Desktop app (`Mulic Desktop`):** copy the Client ID and Client Secret into your GitHub repository secrets:
   - `MULIC_DRIVE_DESKTOP_CLIENT_ID`
   - `MULIC_DRIVE_DESKTOP_CLIENT_SECRET`

Never commit `*.jks`, `key.properties`, or `client_secret_*.json`.

---

## Step 5: Connect Inside Mulic

Open **Settings → Backup and restore → Google Drive Sync & Backup**, connect your Google account, and use:
- **Sync stats now** / **Auto-sync stats (12h)** for conflict-free cross-platform listening history sync.
- **Back up to Google Drive** / **Restore from Google Drive** for full database and settings backups.

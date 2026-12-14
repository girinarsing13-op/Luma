# Privacy Policy — LUMA

**Developer:** NARVO STUDIO  
**Application ID:** `com.narvo.luma`  
**Version:** `1.0.0`

LUMA is built to run locally on your Android device.

## What LUMA does NOT do
- **No accounts or sign-in.**
- **No analytics, crash telemetry, ad SDKs, or tracking.**
- **No background uploads of your notifications, messages, call history, or location.**
- **No cleartext HTTP traffic** (`android:usesCleartextTraffic="false"`).

## Data processed on your device
- **Notifications & media metadata:** When you grant Notification Access, LUMA reads active notifications and media playback state strictly in memory on your phone to display them in the Live Capsule. Message text and notification bodies are never written to disk or sent off your device.
- **Settings:** Your preferences are stored locally in Android DataStore (`nova_island_settings.preferences_pb`). Android backup rules include only your preferences file and explicitly exclude temporary pop-up backup state.
- **Diagnostic reports:** The optional **Notification report** and **Problem report** screens keep technical metadata (package names, categories, flags, pass/fail status) in memory only — never message text, sender names, phone numbers, or destinations — and are shared only if you manually tap **Copy report**.

## Optional network connections (off by default)
LUMA makes zero network requests unless you explicitly turn on or trigger one of these three optional features:
1. **Synced lyrics (LRCLIB):** Off by default. If you opt in, LUMA queries `lrclib.net` over HTTPS using only the current song title, artist, album, and track duration.
2. **Real street map (OpenFreeMap):** Off by default. If you opt in from Live preview, LUMA loads vector map tiles from OpenFreeMap (`tiles.openfreemap.org`, data © OpenStreetMap contributors) over HTTPS. If you choose **Use my location**, Android grants coarse/fine location while in use solely to centre the map and never saves it.
3. **Update check (GitHub Releases):** Triggered only when you enter a repository and tap **Check for updates** in **About**. LUMA queries `api.github.com` over HTTPS and opens the release or APK link in your browser. It never downloads or installs code in the background.

## Permissions
Every permission in LUMA is requested only when needed for its specific feature and can be revoked at any time in Android Settings:
- **Display over other apps (`SYSTEM_ALERT_WINDOW`):** Required to draw the Live Capsule over other apps.
- **Notification access:** Required to read active notifications and media controls from apps you allow.
- **Optional permissions:** Notifications (`POST_NOTIFICATIONS`), Nearby devices (`BLUETOOTH_CONNECT`), Phone state / Answer calls (`READ_PHONE_STATE`, `ANSWER_PHONE_CALLS`), Companion Device (for optional Hide system pop-ups), Record audio (only if you enable optional Audio-reactive music wave), Location (only if you opt into the real map), Accessibility overlay (optional status-bar overlay with `canRetrieveWindowContent="false"`), and Battery optimisation exemption.

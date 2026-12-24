# SpotifyAuto

**A minimalist, Spotify-focused custom Android Auto car display — keeping all music and call audio strictly on your phone.**

SpotifyAuto is a heavily customized fork of [BetterAuto](https://github.com/simoneluconi/BetterAuto) (an open-source Kotlin implementation of the Android Auto protocol). Instead of hijacking your audio or showing a cluttered launcher, SpotifyAuto turns your Android Auto screen (USB or Wireless — e.g. aftermarket portable screens like **Orllo LX AutoPlay**, OpenAuto/Crankshaft, etc.) into a clean, AMOLED-black Spotify player with live queue/playlist control, dynamic album-art colors, animated weather, call banners, and optional real Google Maps / Waze / Yanosik mirroring via Shizuku.

> **Important Disclaimer:** This is a **personal, unofficial, experimental hobby project** created for educational and personal use only. It is **not** created by, affiliated with, sponsored by, or endorsed by **Google LLC**, **Spotify AB**, **Samsung Electronics**, or the original **BetterAuto** author. **Android Auto** is a trademark of Google LLC; **Spotify** is a trademark of Spotify AB. No proprietary Google or Android Auto certificates/keys are included in this repository. Use at your own risk — provided as-is without warranty under the GNU GPL v3.0 license.

---

## Features

- **Audio stays on your phone:** Music never gets captured or routed through Android Auto (`carriesSound = false`), so you keep using your car's native Bluetooth, AUX, or phone speakers with zero screen-capture popups.
- **Dynamic Spotify player UI:**
  - `Archivo` typography and dynamic song-color palette extraction from album art.
  - Smooth GPU-accelerated slide animations on track changes and skips, with zero album-cover flicker.
  - **3-second Connect Greeting Card** displaying your Spotify profile picture, username, and a dynamic gradient extracted from your avatar.
  - **Standby Clock** when Spotify isn't playing, showing a large clock, your local city, and animated live weather ([Open-Meteo](https://open-meteo.com/) — no API key needed).
  - **Sleep / Awake Mode** (auto-hides transport buttons after 6 s of inactivity, wakes on touch with an accidental-skip guard).
- **Queue & Playlists drawer:**
  - Slide up from the bottom arrow (opens **Playlists** from standby, **Queue** while playing; auto-hides after 12 s of inactivity).
  - View, reorder, jump to, or delete upcoming tracks in your queue.
  - Browse your Spotify playlists in **List** or **Tiles** mode, play a playlist directly, or add individual tracks to the queue.
- **Call Popups (Phone & Messenger / VoIP):**
  - Clean incoming-call banner and blurred on-call card with contact photo and live timer — without popping up on your phone's screen.
- **Optional Real Map App Mirroring (Shizuku, Android 14+):**
  - Mirror real **Google Maps**, **Waze**, **Yanosik**, or any installed navigation app into the album cover slot or fullscreen (no built-in OSM maps).
  - **Tap Maps** to toggle in the cover slot, **hold Maps** for fullscreen, **swipe right from the left edge** to exit fullscreen, and **swipe left from the right edge** to go back (just like Android's native gesture navigation).
  - Built-in touch offset & scale calibration in the phone app's **Navigation** tab.
- **Car UI Customization:**
  - Independent scaling (70%–150%) for home screen and Queue/Playlists, max album cover toggle, sharp/round cover corners, digital vibrance & brightness sliders, custom background & Next Playing colors, and toggleable home elements.
- **Automatic Samsung Modes & Routines Bluetooth-Drop Trigger:**
  - Automatically posts a silent 4-second `"WiFi connected"` notification when wireless Android Auto establishes Wi-Fi (and whenever the head unit tries to reconnect over Bluetooth), letting Samsung Modes & Routines drop the head unit's Bluetooth without Shizuku.

---

## Setup Guide

### 1. Prerequisites
1. **Disable the official Google Android Auto app** on your phone (or clear its defaults) so it doesn't intercept the connection before SpotifyAuto.
2. **Install the SpotifyAuto APK** on your Android phone (Android 10+ required; Android 14+ for Shizuku map mirroring).
3. Open **SpotifyAuto** → **Setup** and grant:
   - **Notifications** (required for the Samsung Routines trigger and status alerts)
   - **Notification access** (required to read Spotify playback state & call banners)
   - **Location** (optional, for city name & local weather)
   - **Bluetooth & Nearby Wi-Fi** (when setting up Wireless)

### 2. TLS Certificate (for head units that verify Google's certificate)
Open-source head units (Crankshaft / OpenAuto) work out of the box. Many factory and wireless aftermarket screens (such as **Orllo LX AutoPlay**) require an Android Auto TLS certificate:
1. In **SpotifyAuto**, open **Phone certificate** (or **Settings → Advanced → Phone certificate**).
2. Download the certificate and private key from [iscle/android-auto-certificates](https://github.com/iscle/android-auto-certificates/tree/main/android-auto/latest).
3. Import both PEM files in SpotifyAuto. They are saved locally in app data and persist across updates.

### 3. Connect Spotify (for Queue, Next Playing & Playlists)
1. Go to the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard) and create an app.
2. Add the exact Redirect URI:
   ```text
   betterauto://auth/spotify
   ```
3. Copy your **Client ID**, paste it into the **Spotify** card on SpotifyAuto's phone home screen, and tap **Sign in**.

---

## Tutorial: Auto-Drop Head Unit Bluetooth with Samsung Modes & Routines (No Shizuku Needed)

### Why is this useful?
Wireless Android Auto screens (like **Orllo LX AutoPlay**) require Bluetooth **Calls (HFP)** to stay enabled in order to wake up and hand over Wi-Fi credentials. However, once Wi-Fi connects, keeping that Bluetooth HFP link alive causes phone calls to route through the screen instead of your phone or car stereo. Because Android 13+ blocks regular third-party apps from disconnecting another device's system Bluetooth connection without Shizuku, **Samsung Modes & Routines** can do it cleanly as a system app — surviving reboots forever!

### Step-by-step setup (Samsung One UI)
1. Open your phone's **Settings** → **Modes and Routines** *(Polish: Ustawienia → Tryby i procedury)*.
2. Switch to the **Routines** tab at the bottom *(Procedury / Rutyny)* — **not** the *Modes* tab — and tap **`+`** in the top-right corner to create a brand-new empty routine.
3. Under **If** *(Jeśli)*, tap **`+`**:
   - Select **Notification received** *(Otrzymano powiadomienie)*.
   - Pick App: **SpotifyAuto**.
   - Set Keyword *(Słowo kluczowe)* to:
     ```text
     WiFi connected
     ```
   - Tap **Done** *(Gotowe)*.
4. Under **Then** *(Wtedy)*, tap **`+`**:
   - Select **Connections** *(Połączenia)* → **Disconnect Bluetooth device** *(Rozłącz urządzenie Bluetooth)*.
   - Pick your head unit (e.g. **Orllo**).
   - Tap **Done** *(Gotowe)*.
5. Under **When routine ends** *(Po zakończeniu procedury)*, make sure reverse actions are **off** so Samsung doesn't reconnect Bluetooth afterwards.
6. Tap **Save** *(Zapisz)*.

### Test it right away
1. Connect your phone to your head unit (or any test Bluetooth device selected in the routine).
2. Open **SpotifyAuto → Wireless**, scroll down to **Auto-drop Bluetooth (Routines)**, and tap **Test notification**.
3. SpotifyAuto sends a silent `"WiFi connected"` notification (auto-dismisses after 4 s) and your Samsung Routine immediately disconnects the head unit's Bluetooth.

> **How it works while driving:** The millisecond SpotifyAuto finishes connecting over Wi-Fi — and any time the head unit tries to reconnect over Bluetooth during the session — SpotifyAuto fires the silent `"WiFi connected"` notification and Samsung instantly drops the Bluetooth link while your Wi-Fi car screen stays connected.

---

## Optional: Real Google Maps / Waze / Yanosik Mirroring (Shizuku)

Requires **Android 14+** and [Shizuku](https://shizuku.rikka.app/):
1. Install **Shizuku** (free, no root or PC required).
2. Enable **Wireless debugging** in Android **Developer options**.
3. Open **Shizuku → Pairing**, pair with the 6-digit code, then go back and tap **Start**.
4. Open **SpotifyAuto → Navigation**, tap **Allow**, and pick your preferred map app (Google Maps, Waze, Yanosik, etc.).
5. **Car screen gestures:**
   - **Tap Maps:** toggle mirrored map in the album cover slot
   - **Hold Maps:** open fullscreen
   - **Swipe right from the left edge (fullscreen):** exit fullscreen back to Spotify
   - **Swipe left from the right edge (fullscreen or cover slot):** Go Back (sends Android Back to the map app)

---

## Building from Source

Requires **Android Studio** (or JDK 17 + Android SDK):

```bash
# Windows (PowerShell)
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug

# macOS / Linux
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

---

## Credits & Acknowledgments

SpotifyAuto stands on the shoulders of awesome open-source projects:

- **[simoneluconi/BetterAuto](https://github.com/simoneluconi/BetterAuto)** — Original author of BetterAuto and its from-scratch Kotlin Android Auto protocol, virtual display streaming, wireless handshake, and Shizuku app-display host. This project is a modified fork of BetterAuto.
- **[iscle/android-auto-certificates](https://github.com/iscle/android-auto-certificates)** — Public Android Auto TLS certificates used with strict head units.
- **[Shizuku](https://github.com/RikkaApps/Shizuku)** — Unprivileged ADB/shell binder bridge used for optional real map app mirroring.
- **[Open-Meteo](https://open-meteo.com/)** — Free weather API powering the live car weather widget.
- **[opencardev/aasdk](https://github.com/opencardev/aasdk)** — Android Auto protocol protobuf definitions (GPLv3).

---

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — the same license as the upstream [BetterAuto](https://github.com/simoneluconi/BetterAuto) repository. See [LICENSE](LICENSE) for full terms.

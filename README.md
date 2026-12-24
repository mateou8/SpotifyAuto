# 🎵 SpotifyAuto

**Turn your small Android Auto screen into a clean, minimalist Spotify player — without sending any audio to it.**

![SpotifyAuto on a portable car display](screenshots/hero.jpg)

SpotifyAuto is a lightweight, customized fork of [BetterAuto](https://github.com/simoneluconi/BetterAuto). It acts purely as a **screen + touch controller** for Spotify: all music and phone calls stay on your phone (or your car's real Bluetooth / AUX), never on the Android Auto display.

[⬇️ Download APK](https://github.com/mateou8/SpotifyAuto/releases/latest) · [📸 Screenshots](#-screenshots) · [💡 Why I Made This](#-why-i-made-this) · [✨ Features](#-features) · [🚀 Easy Setup](#-easy-setup) · [🤖 Samsung Routines Guide](#-samsung-modes--routines-guide-no-shizuku) · [🗺️ Optional Maps](#️-optional-google-maps--waze--yanosik-mirroring) · [🙏 Credits](#-credits)

## ⬇️ Download

👉 **[Download the latest SpotifyAuto APK](https://github.com/mateou8/SpotifyAuto/releases/latest)** *(Android 10+ required; Android 14+ for optional Shizuku map mirroring)* — open on your phone, tap the `.apk` under **Assets**, and install.

> [!WARNING]
> **Important Disclaimer:** This is a **personal, unofficial, experimental hobby project** created for educational and personal use only. It is **not** created by, affiliated with, sponsored by, or endorsed by **Google LLC**, **Spotify AB**, **Samsung Electronics**, or the original **BetterAuto** author. **Android Auto** is a trademark of Google LLC; **Spotify** is a trademark of Spotify AB. No proprietary Google or Android Auto certificates or keys are included in this repository. Use at your own risk — provided as-is without warranty under the GNU GPL v3.0 license.

---

## 📸 Screenshots

| Sleep / Ambient Mode *(auto-hides buttons after 6 s)* | Awake Controls *(tap anywhere to wake)* |
|---|---|
| ![Sleep mode now playing](screenshots/sleep_player.jpg) | ![Awake controls with dynamic song colors](screenshots/awake_controls.jpg) |

**Playlists Tiles View** *(swipe up from the bottom bar)*
![Playlists tiles drawer](screenshots/playlists_tiles.jpg)

---

## 💡 Why I Made This

If you have a **small portable Android Auto display** in a car that already has its own Bluetooth stereo or AUX, you probably know how annoying it is:
- Normal Android Auto feels cramped on small screens.
- **Having two Bluetooth audio devices at once** (the portable screen + your car's real stereo) is a nightmare — music and phone calls constantly jump to the wrong device or end up playing out of the tiny screen's speaker!

**SpotifyAuto fixes that:**
- 🔇 **Zero audio sent to Android Auto:** Your screen is strictly a clean display + controls. Just turn **OFF Bluetooth Audio (Media)** on your Android Auto screen in your phone's Bluetooth settings, and let all sound go to your car's real speakers.
- 🎯 **Small & focused on purpose:** Instead of trying to do everything, SpotifyAuto focuses on a small set of features done really well — Spotify playback, queue & playlists, clock/weather, call info popups, and optional map mirroring.
- 📱 **Tested on Samsung only:** Built and tested **only on a Samsung phone (One UI)** with a portable wireless screen (**Orllo LX AutoPlay**). It may work on other Android phones and head units too, just expect a few quirks on untested setups!

---

## ✨ Features

- 🔊 **Audio stays on your phone** — No audio capture, no screen-recording popups, and no fighting between two Bluetooth devices.
- 🎨 **Dynamic album-art player** — Smoothly shifts colors to match every song's cover, with fluid slide animations on skips and zero cover flicker.
- 👋 **Personal welcome screen** — Greets you for 3 seconds when connecting with your Spotify profile picture, username, and a custom gradient made from your avatar.
- 🕒 **Big standby clock & live weather** — When Spotify isn't playing, shows a clean full-screen clock with your city and animated weather ([Open-Meteo](https://open-meteo.com/), no account or API key needed).
- 😴 **Auto-sleep mode** — Controls fade away after 6 seconds so the screen looks super clean while driving; tap anywhere to wake them back up (with accidental-skip protection).
- 📋 **Queue & Playlists from the car** — Swipe up from the bottom bar to reorder, jump to, or delete songs in your queue, or browse playlists in **List** or **Tiles** view and add tracks straight to the queue.
- 📞 **Clean Call popups** — Shows incoming and active **Phone, Messenger, WhatsApp**, and VoIP calls with caller photo & live timer on the car screen — without taking over your phone screen.
- 🗺️ **Optional real Maps mirroring (Android 14+ & Shizuku)** — Mirror real **Google Maps, Waze, Yanosik**, or any map app right into the album cover spot or fullscreen, with built-in touch calibration.
- 🎛️ **Make it yours** — Separate UI scaling (70%–150%), max album cover toggle, sharp or round corners, brightness & digital vibrance sliders, custom background & "Next playing" colors, and toggles for every home element.
- 🤖 **Built-in Samsung Routines trigger** — Automatically sends a silent `"WiFi connected"` notification when Wi-Fi connects so Samsung Routines can drop the screen's Bluetooth and connect your car's real stereo automatically.

---

## 🚀 Easy Setup

### Step 1 — Prep your phone
1. **Disable Google's official Android Auto app** (or clear its defaults) so it doesn't grab the connection before SpotifyAuto.
2. **Turn OFF Bluetooth Audio for your Android Auto screen:**
   - Open your phone's **Settings → Connections → Bluetooth** → tap the ⚙️ gear next to your AA screen → turn **Audio (Media)** **OFF**.
   - *(Keep **Calls** ON only if your wireless screen needs it to wake up Wi-Fi — the Samsung Routine below will automatically disconnect it the moment Wi-Fi connects!)*
3. **Install the [latest SpotifyAuto APK](https://github.com/mateou8/SpotifyAuto/releases/latest)** *(Android 10+ required; Android 14+ if you want Shizuku map mirroring)*.
4. Open **SpotifyAuto → Setup** and allow:
   - 🔔 **Notifications** *(needed for the Samsung Routines trigger)*
   - 🎧 **Notification access** *(reads what's playing on Spotify & call popups)*
   - 📍 **Location** *(optional — for your city & live weather)*
   - 📡 **Bluetooth & Nearby Wi-Fi** *(for wireless connection)*

### Step 2 — Import a TLS Certificate *(if your screen needs one)*
Open-source head units (like Crankshaft / OpenAuto) work right away with the included self-signed development certificate. Factory head units and some aftermarket wireless screens check for a certificate they trust:
1. Open **SpotifyAuto → Phone certificate**.
2. If you have a certificate and matching private key (`.pem`) accepted by your head unit, tap **Import** to load them — SpotifyAuto saves them locally on your phone so you only do this once.

### Step 3 — Link Spotify *(for Queue, Next Playing & Playlists)*
1. Open the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard) and click **Create app** (it's free).
2. Under **Redirect URIs**, add this exact link and save:
   ```text
   betterauto://auth/spotify
   ```
3. Copy your **Client ID**, paste it into the **Spotify** card in SpotifyAuto, and tap **Sign in**.

---

## 🤖 Samsung Modes & Routines Guide (No Shizuku!)

### Why set this up?
Wireless portable screens (like **Orllo LX AutoPlay**) require Bluetooth **Calls** to be on just to start Wi-Fi — which leaves you stuck with **two Bluetooth devices** in your car and calls going to the small screen.

With one quick **Samsung Routine**, the instant SpotifyAuto connects over Wi-Fi, your Samsung phone will automatically **disconnect the screen's Bluetooth**, **connect to your car's real stereo**, and **open Spotify** — no Shizuku needed, and it keeps working forever even after phone restarts!

### How to set it up
1. Open **Settings → Modes and Routines** *(Polish: Ustawienia → Tryby i procedury)*.
2. Tap the **Routines** tab at the bottom *(Procedury)* — **not** *Modes* — and tap **`+`** to create a new routine (e.g. name it **`Car`**).
3. Tap **If (`+`)** *(Jeśli)*:
   - Choose **Notification received** *(Otrzymano powiadomienie)*.
   - **App** *(Aplikacje)*: **SpotifyAuto**.
   - **Notification keyword** *(Powiadomienia)*:
     ```text
     WiFi connected
     ```
   - Tap **Done** *(Gotowe)*.
4. Tap **Then (`+`)** *(Wtedy)* and add:
   1. **Disconnect from a Bluetooth device** *(Odłączenie od urządzenia Bluetooth)* → select your portable AA screen (e.g. `ORLLO_LX-AUTOPLAY...`).
   2. *(Optional)* **Open an app** *(Otwórz aplikację)* → **Spotify**.
   3. **Connect to a Bluetooth device** *(Połącz z urządzeniem Bluetooth)* → select your **car's real Bluetooth stereo** (e.g. `MB Bluetooth`).
   4. *(Optional)* **Separate app sound** *(Osobny dźwięk aplikacji)* → App: **Spotify**, Audio device: **Bluetooth**.
5. Set **Keep routine running until** *(Zachowaj procedurę do)* to **Always** *(Zawsze)*.
6. Tap **Save** *(Zapisz)*.

> [!TIP]
> **Test it from your couch!** Open **SpotifyAuto → Wireless**, scroll to **Auto-drop Bluetooth (Routines)**, and tap **Test notification**. SpotifyAuto sends the exact silent `"WiFi connected"` notification (vanishes after 4 s) so you can immediately see your Routine fire and switch Bluetooth!

---

## 🗺️ Optional: Google Maps / Waze / Yanosik Mirroring

Want real navigation on your screen too? *(Requires **Android 14+** and free [Shizuku](https://shizuku.rikka.app/) — no root or PC needed!)*

1. Install **Shizuku**, enable **Wireless debugging** in Android **Developer options**, pair Shizuku, and tap **Start**.
2. Open **SpotifyAuto → Navigation**, tap **Allow**, and pick your favorite map app (Google Maps, Waze, Yanosik, etc.).
3. If taps feel slightly shifted on your display, tweak them anytime under **Navigation → Touch calibration**.

### Car Screen Gestures
| Gesture | What it does |
|---|---|
| 👆 **Tap** the Maps button | Show / hide maps in the album cover slot |
| 👆 **Hold** the Maps button | Open maps in fullscreen |
| 👉 **Swipe right** from the left edge *(fullscreen)* | Exit fullscreen back to Spotify |
| 👈 **Swipe left** from the right edge *(maps or playlists)* | **Go Back** (just like a normal Android phone!) |

---

<details>
<summary>🛠️ <strong>For Developers: Building from Source</strong> (click to expand)</summary>

Requires **Android Studio** (or JDK 17 + Android SDK):

```powershell
# Windows (PowerShell)
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug
```

```bash
# macOS / Linux
./gradlew assembleDebug
```

The compiled APK is saved to `app/build/outputs/apk/debug/app-debug.apk`.

</details>

---

## 🙏 Credits

SpotifyAuto wouldn't exist without these great open-source projects:

- **[simoneluconi/BetterAuto](https://github.com/simoneluconi/BetterAuto)** — Original author of BetterAuto and its from-scratch Kotlin Android Auto protocol, virtual display streaming, wireless handshake, and Shizuku app-display host. This project is a modified fork of BetterAuto.
- **[Shizuku](https://github.com/RikkaApps/Shizuku)** — Unprivileged shell bridge used for optional real map app mirroring.
- **[Open-Meteo](https://open-meteo.com/)** — Free weather API powering the animated car weather display.
- **[opencardev/aasdk](https://github.com/opencardev/aasdk)** — Android Auto protocol protobuf definitions (GPLv3).

---

## 📄 License

Licensed under the **GNU General Public License v3.0 (GPL-3.0)** — the same license as the upstream [BetterAuto](https://github.com/simoneluconi/BetterAuto) repository. See [LICENSE](LICENSE) for details.

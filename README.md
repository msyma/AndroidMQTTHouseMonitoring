<div align="center">
  <img src="app/src/main/res/mipmap-xxhdpi/app_icon.png" alt="MyHouse App Icon" width="96" height="96" />

  <h1>MyHouse — Android MQTT House Monitoring</h1>

  <p>
    <strong>A modern dark-themed Android client for remote home camera monitoring, motion activity analytics, and server telemetry over MQTT.</strong>
  </p>

  <p>
    <img src="https://img.shields.io/badge/Kotlin-1.9.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
    <img src="https://img.shields.io/badge/Android-API%2024%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android API 24+" />
    <img src="https://img.shields.io/badge/Target%20SDK-34-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Target SDK 34" />
    <img src="https://img.shields.io/badge/Protocol-MQTT%20v3-660066?style=for-the-badge&logo=eclipsemosquitto&logoColor=white" alt="MQTT" />
    <img src="https://img.shields.io/badge/UI-Material%203-0B1120?style=for-the-badge&logo=materialdesign&logoColor=10B981" alt="Material 3" />
  </p>
</div>

---

## Overview

**MyHouse** is a lightweight native Android application built with Kotlin for browsing home security camera snapshots, analyzing hourly motion activity, and checking remote server storage usage over **MQTT**.

Designed with a sleek dark-slate **Material 3** interface, the app handles unstable mobile networks gracefully through automatic MQTT reconnection and subscription recovery, caches downloaded images locally with automatic LRU eviction, and provides a responsive portrait & landscape photo viewer with smooth pinch-to-zoom gestures.

---

## Screenshots

### Core App Flow (Portrait)

<table>
  <tr>
    <td align="center" width="25%">
      <img src="AppImages/Logging.png" alt="MQTT Broker Login Screen" width="220" /><br />
      <sub><b>1. Broker Connection</b><br />Connect to any MQTT broker with username &amp; password authentication</sub>
    </td>
    <td align="center" width="25%">
      <img src="AppImages/Main.png" alt="Monitoring Dashboard" width="220" /><br />
      <sub><b>2. Monitoring Dashboard</b><br />Live status badge, 5 camera views, activity chart &amp; server storage</sub>
    </td>
    <td align="center" width="25%">
      <img src="AppImages/Camera2.png" alt="Camera Viewer Portrait" width="220" /><br />
      <sub><b>3. Camera Viewer</b><br />Night-vision frame, ±10 jumps, date scrubber &amp; pinch-to-zoom</sub>
    </td>
    <td align="center" width="25%">
      <img src="AppImages/Camera1.png" alt="Fullscreen Camera View Portrait" width="220" /><br />
      <sub><b>4. Fullscreen Mode</b><br />Distraction-free preview with floating menu toggle</sub>
    </td>
  </tr>
</table>

### Landscape & Immersive Viewer

<table>
  <tr>
    <td align="center" width="50%">
      <img src="AppImages/camera_side.png" alt="Landscape Camera Viewer with Controls" width="460" /><br />
      <sub><b>Landscape Viewer with Controls Dock</b> — Quick frame stepping, ±10 navigation, and timestamp preview</sub>
    </td>
    <td align="center" width="50%">
      <img src="AppImages/camera_full.png" alt="Landscape Fullscreen Camera View" width="460" /><br />
      <sub><b>Immersive Landscape Fullscreen</b> — Full-bleed high-resolution snapshot inspection with pinch-to-zoom</sub>
    </td>
  </tr>
</table>

---

## Features

- **MQTT connection:** Connects to an MQTT broker with username and password using Eclipse Paho. If the network drops, it reconnects automatically, restores active subscriptions, and updates the status indicator in the UI.
- **Dashboard & stats:** Quick buttons for 5 camera zones (`Front Left`, `Front Right`, `East`, `West`, `North Door`), an hourly activity chart made with MPAndroidChart (comparing front cameras against the rest), and a server disk usage box.
- **Photo viewer:** Step through archived snapshots one by one, jump by 10 (`-10` / `+10`), or scrub through timestamps (`«` / `»`) before downloading a specific frame. Includes pinch-to-zoom, panning, zoom reset, and a fullscreen toggle that works in both portrait and landscape.
- **Local cache:** Downloaded images are saved locally so revisiting a photo is instant. The cache stays under 50 MB by automatically removing the oldest files, and large images are downsampled (max 2048 px) to avoid memory issues.

## Built with

- **Kotlin** & **Coroutines** (`StateFlow`, `SharedFlow`)
- **Material 3** (dark theme), **ViewBinding**, **Jetpack Navigation**
- **Eclipse Paho MQTTv3** (`1.2.5`)
- **MPAndroidChart** (`v3.1.0`)

## Code overview

- `MainActivity.kt` - hosts the navigation graph and displays connection lost / restored notifications
- `FirstFragment.kt` - broker login screen
- `SecondFragment.kt` - dashboard with camera buttons, activity chart, and storage readout
- `ThirdFragment.kt` / `ThirdViewModel.kt` - photo viewer UI, archive navigation, and bitmap decoding
- `MqttClientManager.kt` - MQTT client lifecycle, auto-reconnect, message handling, and image cache
- `ZoomImageView.kt` - custom `AppCompatImageView` with pinch-to-zoom and drag support
- `Constants.kt` - MQTT topics, timeouts, and cache size settings

## Security note

The private server request payloads and internal paths were removed from [`Constants.kt`](app/src/main/java/com/example/myhouse/Constants.kt) and [`MqttClientManager.kt`](app/src/main/java/com/example/myhouse/MqttClientManager.kt) (`requestMediaList`, `requestDiskUsage`, `requestImage`) before publishing this repo.

If you want to connect this app to your own backend, plug your request logic into those methods. For actual home use, avoid exposing plain MQTT (`tcp://`, port `1883`) to the public internet - use a VPN (e.g. WireGuard or Tailscale) or MQTT over TLS (`ssl://`).

## Building

Requires Android Studio and Android SDK 34 (min SDK 24).

```bash
git clone https://github.com/<your-username>/AndroidMQTTHouseMonitoring.git
cd AndroidMQTTHouseMonitoring
./gradlew assembleDebug
```

Or just open the project in Android Studio and hit **Run**.

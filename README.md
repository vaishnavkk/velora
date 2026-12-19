<div align="center">

# Velora

*Pure-black OLED speed-limit HUD & floating Google Maps badge for Kerala and Tamil Nadu roads.*

<p>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Offline%20Kerala%20DB-SQLite-0F9D58?style=flat-square" alt="Offline Kerala DB" />
  <a href="../../releases/latest">
    <img src="https://img.shields.io/badge/Download-APK-FF2D2D?style=flat-square&logo=android&logoColor=white" alt="Download APK" />
  </a>
</p>

<img src="docs/velora_demo.gif" width="280" alt="Velora Demo" />

</div>

## Why Velora?

- Road speed limits aren't always signposted and vary by state, road class, and vehicle type (`Car` vs. `Bike`).
- Works **100% offline** across Kerala's National Highways, State Highways, MDRs, and municipal limits using official Kerala MVD Gazette rules.
- Stays glare-free on OLED screens at night or floats as a tiny 64 dp badge over Google Maps.

## Screenshots

<div align="center">
<table>
  <tr>
    <th align="center">Highway HUD</th>
    <th align="center">Overspeed Alert</th>
    <th align="center">Floating Popup</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/hud_safe.png" width="220" alt="Highway HUD" /></td>
    <td align="center"><img src="docs/hud_overspeed.png" width="220" alt="Overspeed Alert" /></td>
    <td align="center"><img src="docs/hud_popup.png" width="220" alt="Floating Popup" /></td>
  </tr>
</table>
</div>

## Download & Quick Setup

1. Download the latest APK from **[GitHub Releases](../../releases/latest)** and install it on Android 8.0+.
2. Open **Velora** and grant **Precise Location** (and **Display over other apps** if you want the floating badge over Google Maps).
3. *(Recommended on Samsung / Xiaomi / OnePlus)* Set **App Info → Battery → Unrestricted** so background popup updates stay live.
4. Pick **Car** or **Bike**, tap **Start HUD**, and drive.

## Key Features

- **Offline Kerala Highway Engine** (NH, SH, MDR & municipal limits) + Tamil Nadu support.
- **120fps Pure-Black OLED HUD** with `NumberFlow`-style rolling digits, windshield **Mirror Mode**, and AMOLED burn-in protection.
- **Speed-Limit-Only Floating Popup** (64 dp draggable, edge-snapping badge with `⊘` no-limit sign on narrow lanes).
- **Non-Intrusive School & Hospital Zone Alerts** (temporary amber banner without overwriting the whole highway).
- **Hyundai-Style Overspeed Chime** + **3-Day Auto-Pruning Overspeed Log** + **Parked Auto-Hide**.

## Official Speed Limits Covered

**Kerala** — G.O.(P) No. 15/2023/Tran amended by G.O.(P) No. 9/2024/Trans (`5%` statutory tolerance):

| Road Class | Car (M1) | Bike (2W) |
| :--- | :---: | :---: |
| NH 4+ / 6+ Lane Divided | `100 km/h` | `60 km/h` |
| Other / Undivided NH | `90 km/h` | `60 km/h` |
| SH 4-Lane Divided | `90 km/h` | `60 km/h` |
| Other SH & MDR (e.g., undivided SH 1 / MC Road) | `80 km/h` | `60 km/h` |
| City / Municipal Limits | `50 km/h` | `50 km/h` |

*Also supports **Tamil Nadu** (MoRTH S.O. 1522(E), `0%` buffer, plus Chennai and Tirunelveli city overrides).*

## Build from Source

```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.speedhud.app/.MainActivity
```

> **Disclaimer:** *Posted traffic signs erected by local authorities always legally override general speed-limit tables.*

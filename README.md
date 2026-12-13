# Velora — Kerala & Tamil Nadu OLED Speed Limit HUD

**Velora** is a pure-black OLED automotive speed-limit HUD for Android built for **Kerala** and **Tamil Nadu** road speed regulations, with a smooth floating overlay popup, offline-resilient corridor caching, and a 3-day overspeed episode log.

## Features
- **Official Kerala & Tamil Nadu Speed Rules (`assets/rules.json`)**:
  - **Kerala**: G.O.(P) No. 15/2023/Tran amended by G.O.(P) No. 9/2024/Trans (`NH_SIX_LANE_DIVIDED` / `NH_FOUR_LANE_DIVIDED` 100 km/h, `NH_OTHER` 90 km/h, `SH_FOUR_LANE_DIVIDED` strictly requiring 4-lane divided carriageway at 90 km/h, `SH_OTHER_OR_MDR` including undivided SH 1 / MC Road at 80 km/h, `CITY_LIMIT` 50 km/h, `OTHER_ROAD` 70 km/h for M1 Car; plus `M2_M3_BUS`, `N_GOODS`, `TWO_WHEELER`, `THREE_WHEELER`, and `5%` tolerance buffer).
  - **Tamil Nadu**: MoRTH S.O. 1522(E) & TN City Orders (`Chennai` & `Tirunelveli` overrides, residential `30 km/h`).
  - **Special Zones**: School and hospital zones within `90 m` resolve to `25 km/h` with an exact `25 km/h` alert threshold.
- **Pure-Black OLED HUD & Fluid Motion**:
  - Custom `252 dp` Compose `Canvas` gauge with silver-white to signal-crimson `SweepGradient` arc, tabular numerals (`tnum`), vertical animated digit transitions, pulsing `!` rim badge, and `6 px` 60-second AMOLED burn-in pixel shift.
  - Smooth horizontal sliding `Car · Bike · Bus` segmented pill (`SlidingVehicleSelector`), haptic bouncy dock pills, flowing road context tile, portrait & landscape cockpit layouts, and smooth mirror-mode flip.
- **2 km Local Corridor Cache (`road_cache.json`)**:
  - Fetches an `around:2000` OpenStreetMap Overpass snapshot once every `1,200 m`, persists it locally, and matches `(lat, lon, bearing)` offline on every GPS fix without network drops clearing the speed limit.
- **Edge-Snapping Floating Popup (`OverlayPopupManager`)**:
  - Compact `86 × 112 dp` draggable obsidian pill over other apps (such as Google Maps) with white-to-crimson gradient ring, white live speed, and smooth `ValueAnimator` edge-snapping on release.
- **Parked Auto-Hide & 3-Day Overspeed Log**:
  - Enters dim `"VELORA · PARKED"` mode after `>= 3 min` at `< 3 km/h`, hiding the popup and pausing Overpass lookups until movement resumes (`>= 8 km/h` or `>= 40 m`).
  - Logs single peak-speed episodes per overspeed event to `overspeed_log.json` with automatic 72-hour pruning and an in-app `"Overspeed Log · Last 3 Days"` bottom sheet.

## Tech Stack
- Kotlin `2.0.21`, AGP `8.7.2`, Compose BOM `2024.10.01` (Material 3 + `material-icons-extended`), JDK `17`
- `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`
- `play-services-location:21.3.0`, `datastore-preferences:1.1.1`, `okhttp:4.12.0`, `kotlinx-serialization-json:1.7.3`, `kotlinx-coroutines-android:1.9.0`, `junit:4.13.2`

## Build & Run
```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.speedhud.app/.MainActivity
```

## Disclaimer
Speed limits resolved from OpenStreetMap road metadata and statutory tables are informational aids only. **Posted physical roadside traffic signs and local police restrictions always override general statutory speed-limit tables.** Drive safely and obey all road signage.

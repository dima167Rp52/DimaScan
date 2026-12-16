# DimaScan

DimaScan is an Android Bluetooth LE discovery app with a dark-green radar-inspired interface.

## What version 1.0 does
- Scans for nearby Bluetooth Low Energy advertisements.
- Shows advertised device names when available and signal strength (RSSI).
- Shows a radar-style visualization. Dot positions are decorative, not real bearings or locations.
- Keeps scan results on the device; it does not upload them.

## Important limitations
- It cannot detect every phone. A phone or accessory must be actively advertising a discoverable BLE signal.
- Android and device manufacturers restrict background and nearby-device scanning.
- The app does not identify owners or provide precise positions.
- RSSI is affected by walls, orientation, and interference; it is not an exact distance measurement.

## Build
GitHub Actions builds a debug APK on every push to `main`, and can also be started manually from the Actions tab using **Build DimaScan APK**.

Artifact name: `DimaScan-debug`.

Application ID: `com.dima.dimascan`.

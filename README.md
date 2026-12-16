# DimaScan

DimaScan is an Android nearby Bluetooth discovery app with a dark-green radar-inspired interface.

## Version 1.2 — Live Monitor
- Scans for Bluetooth Low Energy (BLE) advertisements.
- Also starts classic Bluetooth discovery for devices in discoverable mode.
- Shows a device name when available, RSSI signal strength, and an approximate device category when Android provides it.
- Labels the discovery source: BLE, CLASSIC, or both.
- Tracks first/last observation time and how many times a device was seen during the current app session.
- Marks a device as nearby when it was seen within the last 20 seconds; otherwise it is marked as not currently visible.
- Keeps the observation history in app memory only. Closing the app clears it.
- Radar dot positions are decorative, not real bearings or locations.

## Important limitations
- It cannot detect every phone. BLE devices must be advertising; classic Bluetooth devices must be in discoverable mode.
- A device merely having Bluetooth enabled or being paired does not guarantee it will appear.
- Android and device manufacturers restrict nearby-device scanning.
- Device category is based on information Android exposes and may be unknown or approximate.
- RSSI is affected by walls, orientation, and interference; it is not an exact distance measurement.
- The app does not identify owners, connect to devices, or read messages, photos, or other private content.

## Testing with another Android device
On the second device, open its Bluetooth settings and use the pairing / visibility screen if Android offers one. Keep that screen open while DimaScan scans. Not every Android version exposes a permanent visibility switch.

## Build
GitHub Actions is configured to build a debug APK on pushes to the main branch and can also be started manually from the Actions tab.

Artifact name: `DimaScan-debug`.

Application ID: `com.dima.dimascan`.

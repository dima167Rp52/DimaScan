# DimaScan

DimaScan is an Android nearby Bluetooth device discovery app with a dark-green radar-inspired interface.

## Version 1.1
- Scans for Bluetooth Low Energy (BLE) advertisements.
- Also starts classic Bluetooth discovery, which can find devices that have made themselves discoverable in Android Bluetooth settings.
- Shows advertised device names when available and signal strength (RSSI).
- Shows a radar-style visualization. Dot positions are decorative, not real bearings or locations.
- Keeps scan results on the device; it does not upload them.

## Important limitations
- It cannot detect every phone. BLE devices must be advertising; classic Bluetooth devices must be in discoverable mode.
- A tablet or phone that is merely paired, has Bluetooth switched on, or is not currently discoverable may not appear.
- Android and device manufacturers restrict nearby-device scanning.
- The app does not identify owners or provide precise positions.
- RSSI is affected by walls, orientation, and interference; it is not an exact distance measurement.

## Testing with another Android device
On the second device, turn on Bluetooth and open its Bluetooth settings. If Android offers a **Pair new device / Make device visible** option, keep that screen open while DimaScan scans. Not every Android version exposes a permanent visibility switch.

## Build
GitHub Actions builds a debug APK on every push to `main`, and can also be started manually from the Actions tab using **Build DimaScan APK**.

Artifact name: `DimaScan-debug`.

Application ID: `com.dima.dimascan`.

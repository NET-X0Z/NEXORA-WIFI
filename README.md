# NEXORA-WIFI

**Native Android WiFi diagnostics and network visibility toolkit.**

NEXORA-WIFI is being built as a real Android application with Kotlin and Jetpack Compose. The project prioritizes accurate device/network information, transparent permission handling, and a clean monochrome interface with restrained blue accents.

## Planned modules

- WiFi connection details: SSID, BSSID, frequency, RSSI, link speed, and local IP when Android permits access.
- Nearby WiFi analysis: scan results subject to Android location and WiFi scanning restrictions.
- Local network inventory: discover responding devices on a network the user owns or is authorized to assess.
- Credential manager: manage credentials explicitly supplied by the user, read WiFi QR codes, and use supported Android sharing flows.
- Diagnostics: connectivity, gateway, DNS, and latency checks.
- Security notes: explain security configuration and platform limitations without attempting to obtain credentials from networks without authorization.

## Platform and toolchain

- Kotlin
- Android Gradle Plugin
- Jetpack Compose + Material 3
- Minimum Android API: 26
- Compile/target Android API: 35
- GitHub Actions for CI builds

## Important platform and security boundaries

Android does not provide ordinary third-party apps unrestricted access to saved WiFi passwords. NEXORA-WIFI will not claim it can reveal arbitrary nearby network passwords or bypass WiFi authentication. Passwords can be managed when provided by the user, obtained from a QR code they are authorized to use, or shared through supported Android mechanisms.

Scanning and device discovery are subject to Android permissions, OS behavior, router isolation, and network configuration. A scan result is not a guarantee that every connected device will be visible.

## Build

The repository CI uses a pinned Gradle version and JDK 17. From a local Android development environment with Android SDK installed:

```bash
gradle :app:assembleDebug
```

Install the generated APK from `app/build/outputs/apk/debug/`.

## Development status

The first milestone establishes the native app structure and a real current-WiFi information screen. Features will be implemented and tested incrementally; unavailable values must be shown as unavailable rather than fabricated.

## License

License has not yet been selected.

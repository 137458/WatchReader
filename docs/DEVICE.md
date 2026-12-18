# Device Verification

## Target

- Mainland China OPPO Watch X2, device ID OWW251.
- ColorOS Watch firmware `OWW251_11_A.319`, Android 11 / API 30.
- Wear Compose is an app UI dependency; runtime behavior must not assume Wear OS services.

## Release Check

On 2026-12-17, Release 3.0.0 was installed over the existing app with `adb install -r`, preserving its data. The installed APK SHA-256 was `C2FA9D3916369B613FF9693A66CB73EE9E772D26EB4A647CDF6179C56AC82412`, matching the host artifact recorded that day.

The app launched and ColorOS `dumpsys vibrator` recorded a WatchReader request through `LinearmotorVibrator` using effect 302, strength 2, non-looping. This verifies the system call path, not the motor's physical intensity or perceived feel. The implementation evidence is in [ADR-026](adr/ADR-026-oppo-linearmotor-haptics.md).

## Remaining Device Checks

- Crown direction and response at slow and fast rotation, scroll boundaries, and continuous scrolling across all lists and overlays.
- Round-screen clipping and touch targets across the full UI.
- Subjective haptic feel, return gestures, and the full Wear Compose component set on this ROM.
- LAN upload and backup/restore through the device's network and file-picker stack.

The Release smoke check did not cover those workflows. No ADB device was connected during the separate 2026-12-18 host verification.

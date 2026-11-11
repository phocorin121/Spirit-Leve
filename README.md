# LEVEL PRO

A simple Android spirit level and inclinometer for furniture, DIY, and bicycle assembly.

- Modes: bar level, bullseye two-axis level, 0–180° inclinometer
- Gravity sensor with accelerometer fallback and low-pass filtering
- ZERO, HOLD, RESET and two-position calibration
- One-tap top-right quick settings: font size S/M/L, black/white/blue colors, hide all controls while keeping Settings accessible
- System-locale Japanese and English; offline operation

## Build
Use JDK 17, Android SDK 35 and Gradle 8.9. Run `gradle :app:assembleDebug`, or download the debug APK from the GitHub Actions artifact after a successful build.

## Accuracy
0.1° is display resolution, **not** a guaranteed absolute accuracy. Calibrate by placing the phone on a stable, approximately level surface and rotating it 180° in the same plane. Phone cases/camera bumps introduce errors. Not suitable for safety-critical bicycle or structural assessment; verify with a calibrated professional instrument.

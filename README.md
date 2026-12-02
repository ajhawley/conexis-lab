# Conexis Lab (unofficial)

An owner-side Android investigation project for the Yale Conexis L1. The first milestone is deliberately diagnostic: discover BLE advertisements, connect to a selected device, and list its GATT services and characteristic properties.

**This build does not unlock the door, enrol or remove tags, read GATT characteristic values, or write anything to the lock.** It is intended to collect protocol evidence before any credential or lock-state operation is attempted.

## Build with GitHub Actions

1. Create an empty GitHub repository.
2. Extract this ZIP and upload/commit the contents of the `conexis-lab` folder to the repository root (the `.github` folder must be at the root).
3. Push to `main` or `master`, or open **Actions → Build Android APK → Run workflow**.
4. Open the completed workflow run and download the `conexis-lab-debug-apk` artifact.
5. Extract the artifact ZIP; it contains `app-debug.apk`. Install it on your Android phone and grant Nearby devices permission when prompted.

The workflow uses JDK 17, Gradle 9.5.0, Android Gradle Plugin 9.3.1, Kotlin 2.4.21, and Android SDK 36. These tool versions are pinned in the project/workflow rather than relying on a preinstalled runner Gradle version.

## Build locally

Open this folder in a recent Android Studio version that supports AGP 9.3.1, or install JDK 17, Gradle 9.5.0, and Android SDK Platform 36, then run:

```bash
gradle --no-daemon assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## First test procedure

1. Keep a working physical key/tag available and do not reset the lock.
2. Stand close to the lock with the phone's Bluetooth enabled.
3. Open Conexis Lab, grant Nearby devices permission, and tap **Scan**.
4. Let the 15-second scan finish. Note any likely lock advertisement; the app shows device name, BLE address, and signal strength.
5. Tap **Connect and inspect services** for the likely lock. The app enumerates service UUIDs, characteristic UUIDs, property flags, and descriptor counts only.
6. Tap **Share diagnostic report** and attach the report when continuing the investigation.

If the lock does not appear, repeat near the outside and inside of the door, with the app in the foreground. Some devices advertise only briefly or only after a local wake action; do not press reset as a discovery step.

## Why this starts without the old Yale SDK

The supplied Conexis L1 APK contains compiled DEX classes whose names include `MobileKeysSyncService`, `MobileKeysWrapper`, `RFIDTagManager`, `CreatePinUserAsync`, `DeletePinUserAsync`, and `WritePinUserListToSeosAsyncTask`. It also contains Yale service URL strings. In the APK archive, the app logic is in `classes.dex` through `classes4.dex`; there was no standalone JAR/AAR or native `.so` library in the archive listing. This means we cannot currently add the old SDK to this clean project as an ordinary binary dependency.

The first code pass is therefore platform Android BLE only. The next step is to compare the lock's GATT inventory with the old APK's Seos and ASSA ABLOY Mobile Keys flows. Finding the GATT services does not itself create a trusted mobile credential: authenticated Seos key provisioning may still depend on lock-side owner setup or credential material that the old backend issued.

## Safety and scope

- The app performs BLE scan and GATT service discovery only.
- It does not issue GATT reads/writes, unlock commands, resets, PIN changes, card enrolment, or key deletion.
- Do not share raw credential material, private keys, account passwords, or lock PINs in diagnostic reports.
- Keep physical access available while testing. Do not factory-reset until we understand what owner/admin credential state a reset will erase.

## Project layout

```text
app/                         Android app module
  src/main/                   Manifest, resources, and Kotlin source
.github/workflows/android.yml GitHub Actions build workflow
reference/                    Notes from static inspection of the original APK
```

## Current limitations

- No Yale or ASSA ABLOY SDK is linked yet.
- No authentication, key issuance, card provisioning, or unlock flow is implemented.
- The APK notes are based on archive inspection and DEX string/class-name extraction, not full method decompilation. Treat routes and class names as investigation leads, not confirmed working protocol calls.

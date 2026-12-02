# Original Conexis L1 APK: initial static-inspection notes

Source file inspected in this project session: `Conexis L1_3.4.19.apk`

- APK archive contains `classes.dex`, `classes2.dex`, `classes3.dex`, and `classes4.dex`.
- The archive listing contains no standalone `.jar`/`.aar` dependency and no `lib/*/*.so` native library.
- DEX string/class-name inspection found these application classes or references:
  - `com.yale.reallivingmanager.seos.MobileKeysSyncService`
  - `com.yaleresidential.seos.core.MobileKeysWrapper`
  - `com.yale.reallivingmanager.ui.pinuser.RFIDTagManager`
  - `com.yale.reallivingmanager.ui.pinuser.CreatePinUserAsync`
  - `com.yale.reallivingmanager.async.DeletePinUserAsync`
  - `com.yale.reallivingmanager.async.WritePinUserListToSeosAsyncTask`
- Strings include `MobileKeys retrieved from cache.` and `MobileKeys retrieved from server.`
- Strings include RFID/tag flow identifiers such as `prepareKeyToEnterRFIDMode`, `readRFIDTagAddedConfirmation`, and `prepareKeyToDeleteRFIDTag`.
- Strings include Yale UK service hostnames and REST route fragments under `/v1/`, plus the ASSA ABLOY Mobile Keys transport hostname `transport.mobilekeys.assaabloy.net`.

## What is and is not established

The APK clearly contains Yale's Seos/Mobile Keys integration and RFID-tag management components, and it contains references to both server and cache paths for mobile keys. This supports investigating a local/offline path, but it does **not** establish that an app with no existing credential can mint a new lock-trusted Seos key offline.

The strings and class names are evidence of components and code paths, not a recovered wire protocol. Full method decompilation and protocol analysis remain to be done. The new project intentionally does not copy or redistribute Yale/ASSA ABLOY SDK binaries.

For reproducibility, the SHA-256 of the supplied APK in this session was:

`d6a5f4d9ff42c839daa056968f9722346704c4a6ad30455f9e02b5df70d0247a`

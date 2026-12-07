# Publishing to the Meta Horizon Store

Meta checks every uploaded build against its
[manifest requirements](https://developers.meta.com/horizon/resources/publish-mobile-manifest/).
The example apps meet them and can be used as a reference.

## Requirements

| Requirement | Value |
|---|---|
| `targetSdk` | 34 |
| `minSdk` | 29 to 34 (32 recommended) |
| ABI | `arm64-v8a` |
| `android:installLocation` | `auto` |
| `android:excludeFromRecents` on the launcher activity | `true` |
| Intent filter category | `com.oculus.intent.category.VR` |
| `com.oculus.supportedDevices` meta-data | the devices you support |
| `android:networkSecurityConfig` | required, see below |
| `android:debuggable` | not set |
| `android:label` | unique in the store |

`android.hardware.vr.headtracking` is declared by gdx-xr itself. The OpenXR loader has to come from
Khronos or Meta; gdx-xr uses the official Khronos loader.

The network security configuration can be as simple as this file in `res/xml/`:

```xml
<network-security-config>
    <base-config cleartextTrafficPermitted="false">
        <trust-anchors>
            <certificates src="system" />
        </trust-anchors>
    </base-config>
</network-security-config>
```

Remember to raise `versionCode` for every upload.

## Signing

The examples read the release key from `keystore.properties` in the project root. The file is ignored
by Git. A different file can be passed with `-PkeystoreProperties=path`.

```properties
storeFile=C:/keys/upload-key.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

```
./gradlew :examples:orb-popper:android:assembleRelease
```

The APK is written to `build/outputs/apk/release/`. Without `keystore.properties` it stays unsigned.
To use the same setup in your own project, copy `gradle/android-release.gradle` and apply it in your
Android module.

Before uploading, check the APK:

```
apksigner verify -v android-release.apk
aapt2 dump badging android-release.apk
```

Upload it in the Meta Horizon developer dashboard or with `ovr-platform-util`. Store art such as icons
and screenshots is added in the dashboard.

# Quest backend

The Quest backend (`gdx-xr-android`) runs the game natively on Meta Quest headsets. Instead of a
`GLSurfaceView` it uses its own render thread with an EGL context and drives the OpenXR frame loop
directly. A small JNI layer talks to the Khronos OpenXR loader.

## Project setup

The app module needs:

- `minSdk` 29 or higher and `targetSdk` 34
- the `arm64-v8a` ABI only
- libGDX's native library from `gdx-platform:natives-arm64-v8a`, packaged as in any libGDX Android
  project (see the `build.gradle` of the examples)

The OpenXR permissions are added automatically by the loader library. The manifest of your app needs
an activity that launches in VR:

```xml
<application android:label="@string/app_name">
    <meta-data android:name="com.oculus.supportedDevices" android:value="quest2|questpro|quest3|quest3s" />

    <activity
        android:name=".MyActivity"
        android:exported="true"
        android:launchMode="singleTask"
        android:screenOrientation="landscape"
        android:configChanges="density|keyboard|keyboardHidden|navigation|orientation|screenLayout|screenSize|uiMode"
        android:theme="@android:style/Theme.Black.NoTitleBar.Fullscreen">
        <intent-filter>
            <action android:name="android.intent.action.MAIN" />
            <category android:name="android.intent.category.LAUNCHER" />
            <category android:name="com.oculus.intent.category.VR" />
            <category android:name="org.khronos.openxr.intent.category.IMMERSIVE_HMD" />
        </intent-filter>
    </activity>
</application>
```

For a store release a few more entries are required, see
[Publishing to the Meta Horizon Store](store.md).

## Configuration

```java
XrAndroidApplicationConfiguration config = new XrAndroidApplicationConfiguration();
config.setXrApplicationName("My VR Game");
config.setReferenceSpace(XrAndroidApplicationConfiguration.ReferenceSpace.LOCAL_FLOOR);
config.setDisplayRefreshRate(90f);
config.setFoveation(XrAndroidApplicationConfiguration.FoveationLevel.MEDIUM, true);
config.setMultiview(true);
config.setHandTracking(true);
config.setPassthroughAvailable(true);
initialize(new MyGame(), config);
```

| Option | Description |
|---|---|
| `setDisplayRefreshRate(hz)` | Uses the highest supported refresh rate up to `hz`. The switch takes a moment and is logged. The default of 0 keeps the system rate (72 Hz on the Quest 3). |
| `setFoveation(level, dynamic)` | Renders the outer areas of the image at a lower resolution. If `dynamic` is true, the system only goes up to `level` when the GPU needs it. |
| `setMultiview(enabled)` | Single-pass stereo rendering, see below. |
| `setHandTracking(enabled)` | See [Input](input.md). |
| `setPassthroughAvailable(enabled)` | See below. |
| `setUseAudio(enabled)` | Turns `Gdx.audio` on or off. |

`Gdx.files`, `Gdx.audio`, preferences and the clipboard come from libGDX's Android backend.
`Gdx.input` is not used, read VR input from `Xr.input` instead. `Gdx.net` is not available yet.

Rendering follows the OpenXR session state, not `onPause` and `onResume`. When the system menu opens,
the game keeps rendering, but input reads as inactive until it gets focus back.

## Multiview

Multiview (`GL_OVR_multiview2`) renders both eyes with a single draw call. This roughly halves the CPU
time spent on drawing:

| Spinning cube with 1500 extra cubes, Quest 3 | Per eye | Multiview |
|---|---|---|
| CPU time for drawing | ~22 ms per frame | ~11 ms per frame |
| Frame rate (90 Hz display) | 42 to 45 fps | 82 to 87 fps |

To use it, enable it in the configuration and implement `XrMultiviewListener`. Its `renderEyes` method
is called once per frame instead of `renderEye` twice:

```java
public class MyGame extends XrApplicationAdapter implements XrMultiviewListener {
    @Override
    public void create () {
        batch = Xr.session.isMultiviewActive()
            ? new ModelBatch(new XrMultiviewShaderProvider())
            : new ModelBatch();
    }

    @Override
    public void renderEyes (XrStereoCamera camera) {
        draw(camera);
    }

    @Override
    public void renderEye (PerspectiveCamera camera, int eye) {
        draw(camera);
    }
}
```

If the device does not support multiview, and always on the desktop, `renderEye` is used instead.
`Xr.session.isMultiviewActive()` tells you which path is active.

Everything drawn in `renderEyes` needs multiview shaders. `XrMultiviewShaderProvider` converts libGDX's
`DefaultShader`, including lighting, textures, skinning and fog. Custom shaders that use
`u_projViewTrans` and `u_cameraPosition` can be converted with `XrMultiviewShader.toMultiviewVertex`
and `toMultiviewFragment`. `SpriteBatch`, `ShapeRenderer` and the other 2D shaders of libGDX do not
support multiview. Render to `FrameBuffer`s in `render()`, not in `renderEyes`. Foveation and
passthrough work the same with multiview.

`XrStereoCamera` is positioned between the eyes and covers the field of view of both, which is what
sorting and culling need. `getEye(0)` and `getEye(1)` return the exact camera of each eye.

## Passthrough

```java
config.setPassthroughAvailable(true);
```

```xml
<uses-feature android:name="com.oculus.feature.PASSTHROUGH" android:required="false" />
```

`Xr.session.isPassthroughSupported()` tells you whether the device supports it, and
`Xr.session.setPassthroughEnabled(true)` turns it on (call it from the listener). The camera image then shows wherever the alpha of
your rendered image is 0. Clear the screen with `glClearColor(0, 0, 0, 0)` and draw opaque geometry as
usual.

## Running on a headset

1. Enable developer mode for the headset in the Meta Horizon app on your phone. This requires a Meta
   developer account.
2. Connect the headset over USB and allow USB debugging in the headset.
3. Install and start the app:

```
./gradlew :examples:spinning-cube:android:installDebug
adb shell am start -n com.crisestudios.gdx.xr.examples.cube/.android.SpinningCubeActivity
adb logcat -s gdx-xr
```

Installed apps appear in the headset's library under Unknown Sources.

To compare multiview with per-eye rendering, start the spinning cube with extra cubes. The CPU time is
logged every two seconds:

```
adb shell am start -n com.crisestudios.gdx.xr.examples.cube/.android.SpinningCubeActivity --ez multiview false --ei stress 1500
```

# gdx-xr

OpenXR support for [libGDX](https://libgdx.com). Build VR games with the libGDX APIs you already know
and run them on Meta Quest headsets, either standalone or on a PC through Meta Horizon Link or SteamVR.

[![Build](https://github.com/CriseStudiosSoftware/gdx-xr/actions/workflows/build.yml/badge.svg)](https://github.com/CriseStudiosSoftware/gdx-xr/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
[![JitPack](https://jitpack.io/v/CriseStudiosSoftware/gdx-xr.svg)](https://jitpack.io/#CriseStudiosSoftware/gdx-xr)

## Features

- Stereo rendering with `ModelBatch`, shaders and everything else from libGDX 3D
- Head, controller and hand tracking, buttons, triggers, thumbsticks and haptics
- Passthrough (mixed reality)
- Scene2D user interfaces on panels in the world, usable with controllers or fingertips
- Positional sound on top of `Gdx.audio`
- Quest performance options: refresh rate, foveated rendering and single-pass multiview
- Example apps set up for Meta Horizon Store requirements, including release signing

## Platforms

| Platform | Module | OpenXR runtime |
|---|---|---|
| Meta Quest (standalone) | `gdx-xr-android` | Meta Horizon OS |
| Windows PC | `gdx-xr-lwjgl3` | Meta Horizon Link, SteamVR |

Tested on a Quest 3, standalone and over both Meta Horizon Link and Steam Link. The desktop backend renders with OpenGL, so the runtime has to support `XR_KHR_opengl_enable`. Meta
Horizon Link and SteamVR do, the Meta XR Simulator does not.

## Installation

gdx-xr is available through [JitPack](https://jitpack.io/#CriseStudiosSoftware/gdx-xr). Add the
repository to the `repositories` block of your root `build.gradle`:

```groovy
maven { url "https://jitpack.io" }
```

Then add the modules to your libGDX project:

```groovy
// core
api "com.github.CriseStudiosSoftware.gdx-xr:gdx-xr-core:0.1.0"

// lwjgl3
implementation "com.github.CriseStudiosSoftware.gdx-xr:gdx-xr-lwjgl3:0.1.0"

// android
implementation "com.github.CriseStudiosSoftware.gdx-xr:gdx-xr-android:0.1.0"
```

The Android module still needs libGDX's native library (`gdx-platform:natives-arm64-v8a`), just like
a regular libGDX Android project.

## Getting started

A VR game implements `XrApplicationListener`, or extends `XrApplicationAdapter`. It works like a normal
`ApplicationListener` with one addition: drawing happens in `renderEye()`, which is called once for
each eye with a camera that already has the correct pose and projection.

```java
public class MyGame extends XrApplicationAdapter {
    @Override
    public void render () {
        // Game logic, once per frame. Poses are already updated.
        if (Xr.input.isButtonJustPressed(XrHand.RIGHT, XrButton.A)) {
            Xr.input.vibrate(XrHand.RIGHT, 0.5f, 0.1f, 0f);
        }
    }

    @Override
    public void renderEye (PerspectiveCamera eyeCamera, int eyeIndex) {
        // Drawing only, once per eye.
        modelBatch.begin(eyeCamera);
        modelBatch.render(instances, environment);
        modelBatch.end();
    }
}
```

OpenXR and libGDX use the same coordinate system (right-handed, Y up, meters), so there is nothing to
convert. `Gdx.graphics.getWidth()` and `getHeight()` return the size of one eye.

Desktop launcher:

```java
XrLwjgl3ApplicationConfiguration config = new XrLwjgl3ApplicationConfiguration();
config.setXrApplicationName("My VR Game");
config.setReferenceSpace(XrLwjgl3ApplicationConfiguration.ReferenceSpace.LOCAL_FLOOR);
new XrLwjgl3Application(new MyGame(), config);
```

Quest launcher:

```java
public class MyActivity extends XrAndroidApplication {
    @Override
    protected void onCreate (Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        XrAndroidApplicationConfiguration config = new XrAndroidApplicationConfiguration();
        config.setXrApplicationName("My VR Game");
        config.setReferenceSpace(XrAndroidApplicationConfiguration.ReferenceSpace.LOCAL_FLOOR);
        config.setDisplayRefreshRate(90f);
        initialize(new MyGame(), config);
    }
}
```

The Quest app also needs a few manifest entries. See [Quest backend](docs/quest.md) for the full setup.

## Examples

| Example | Description |
|---|---|
| [spinning-cube](examples/spinning-cube) | A minimal scene with controllers, hand tracking, passthrough and a UI panel. Also used for performance tests. |
| [orb-popper](examples/orb-popper) | A small game. Pop floating orbs with the controller, a pinch or your fingertip. Includes sound effects, a high score and a Scene2D menu. |

Run them on the desktop with an active OpenXR runtime:

```
./gradlew :examples:spinning-cube:lwjgl3:run
./gradlew :examples:orb-popper:lwjgl3:run
```

Or install them on a Quest that is connected over USB with developer mode enabled:

```
./gradlew :examples:orb-popper:android:installDebug
```

## Documentation

- [Input](docs/input.md): controllers, buttons, haptics and hand tracking
- [UI panels](docs/ui-panels.md): Scene2D in VR
- [Audio](docs/audio.md): positional sound and output devices
- [Desktop backend](docs/desktop.md): runtimes, reference spaces, testing without a headset
- [Quest backend](docs/quest.md): setup, performance, multiview, passthrough
- [Publishing to the Meta Horizon Store](docs/store.md)

## Status

gdx-xr is at version 0.1.0 and still young, so the API may change before 1.0. Planned next:

- Releases on Maven Central
- Linux and macOS support for the desktop backend
- `Gdx.net` on the Quest

Bug reports and pull requests are welcome, see [CONTRIBUTING.md](CONTRIBUTING.md).

## Building from source

You need JDK 17 or newer to run Gradle and an Android SDK with NDK 28.2 and CMake 3.22.1 for the
Android modules. Point to the SDK in `local.properties` (`sdk.dir=...`), then run:

```
./gradlew build
```

To use a local build in another project, run `./gradlew publishToMavenLocal` and add `mavenLocal()`
to its repositories. The coordinates are then `com.crisestudios:gdx-xr-core:0.1.0` and so on.

## License

gdx-xr is licensed under the [Apache License 2.0](LICENSE).

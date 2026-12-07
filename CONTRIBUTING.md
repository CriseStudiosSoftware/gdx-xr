# Contributing to gdx-xr

Thanks for your interest in gdx-xr! Bug reports, fixes, new features and documentation improvements
are all welcome.

## Reporting bugs

Please open an issue with the bug report template. The most useful information is:

- the platform (Quest standalone, Meta Horizon Link or SteamVR) and the headset
- the log output. gdx-xr logs the runtime, the available extensions and the session states at
  startup. On the Quest you get it with `adb logcat -s gdx-xr OpenXR AndroidRuntime`.
- whether the problem also happens in one of the examples

## Building

You need JDK 17 or newer and an Android SDK with NDK 28.2 and CMake 3.22.1. Point to the SDK in
`local.properties`:

```
sdk.dir=C:\Users\you\AppData\Local\Android\Sdk
```

Then build everything and run the tests:

```
./gradlew build
```

The examples are the easiest way to try a change in the headset:

```
./gradlew :examples:spinning-cube:lwjgl3:run
./gradlew :examples:spinning-cube:android:installDebug
```

See the [docs](docs) for setting up the OpenXR runtimes and the Quest.

## Pull requests

For anything bigger than a small fix, please open an issue first so we can agree on the approach.

- Keep a pull request focused on one change.
- Test it in a headset if it touches rendering, input or the session handling, and say in the pull
  request which platforms you tested.
- Add or update tests in `core` where it makes sense. They run without a headset.
- Update the docs if you change behavior or add an option.
- CI has to pass. It builds all modules and runs the tests and lint.

Pull requests are squash-merged, so the title of the pull request becomes the commit message. Use a
short sentence in the imperative, like "Add hand tracking to the Quest backend".

## Code style

The code follows the libGDX style:

- Tabs for indentation in Java and C++, two spaces in Gradle files (see `.editorconfig`)
- A space between a method name and its parameter list in declarations: `void update (float delta)`
- Javadoc for every public class and method in the API

Some rules specific to VR:

- **No allocations in the per-frame code.** Garbage collection pauses on the Quest cause dropped
  frames. Reuse `Vector3`, `Matrix4`, `Quaternion` and the other math objects.
- **Check every `XrResult`.** Throw a `GdxRuntimeException` with the result name on failure.
- **Frame pacing comes from `xrWaitFrame`.** Don't add VSync or sleeps to the frame loop.
- `render()` is for game logic and `renderEye()` only for drawing. Keep that split in the API.

## License

By contributing, you agree that your contributions are licensed under the
[Apache License 2.0](LICENSE).

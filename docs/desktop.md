# Desktop backend

The desktop backend (`gdx-xr-lwjgl3`) builds on libGDX's `gdx-backend-lwjgl3` and the OpenXR bindings
of LWJGL. `XrLwjgl3Application` starts a regular `Lwjgl3Application`, so `Gdx.files`, `Gdx.audio` and
OpenGL work as usual. The window shows a mirror of the left eye.

It currently supports Windows only.

```java
XrLwjgl3ApplicationConfiguration config = new XrLwjgl3ApplicationConfiguration();
config.setXrApplicationName("My VR Game");
config.setReferenceSpace(XrLwjgl3ApplicationConfiguration.ReferenceSpace.LOCAL_FLOOR);
config.setHandTracking(true);
config.setPassthroughAvailable(true);
new XrLwjgl3Application(new MyGame(), config);
```

Frame pacing comes from the OpenXR runtime. VSync and the frame rate limit are turned off
automatically.

## Runtimes

The game uses whichever OpenXR runtime is active on the PC. It has to support OpenGL
(`XR_KHR_opengl_enable`).

**Meta Horizon Link.** Set Link as the active runtime in the Meta Horizon Link app under Settings,
General, OpenXR Runtime. Connect the headset by cable or Air Link and start the game. Hand tracking and
passthrough are only available after enabling *Developer Runtime Features* and *Passthrough over Meta
Horizon Link* under Settings, Beta, followed by a restart of Link.

**SteamVR.** Set SteamVR as the active runtime under SteamVR Settings, OpenXR. With a Quest, use the
Steam Link app on the headset. SteamVR offers no passthrough, and over Steam Link hands are only
simulated from the controllers.

Runtimes without `XR_FB_passthrough` that offer the `ALPHA_BLEND` environment blend mode use it for
passthrough instead.

If no runtime is active, the game exits with `XR_ERROR_RUNTIME_UNAVAILABLE` and logs a hint.

## Reference spaces

The reference space defines where the origin of the world is. It is set with `setReferenceSpace` and
works the same on the Quest. The space that is actually used is logged at startup.

| Space | Origin | Forward (-Z) |
|---|---|---|
| `STAGE` (default) | Floor, center of the play area | Forward direction of the play area. On a Quest this comes from the boundary setup and can point anywhere. |
| `LOCAL_FLOOR` | Floor below the starting head position | Starting view direction. Needs `XR_EXT_local_floor`, falls back to `STAGE`, then `LOCAL`. |
| `LOCAL` | Starting head position (Y = 0 is roughly eye height) | Starting view direction |

`LOCAL_FLOOR` is a good default for most games, because content placed at negative Z appears in front
of the player.

## Colors

Swapchains use `GL_SRGB8_ALPHA8` when available. libGDX writes gamma-space colors and the compositor
reads them as sRGB, so colors look the same as on a monitor. Do not enable `GL_FRAMEBUFFER_SRGB`.

## Testing without a headset

The SteamVR null driver simulates a headset, which is useful for automated tests of startup, session
states, rendering and shutdown. Close SteamVR and add this to `<Steam>/config/steamvr.vrsettings`:

```json
"steamvr": { "requireHmd": false, "forcedDriver": "null", "activateMultipleDrivers": true },
"driver_null": { "enable": true },
"power": { "turnOffScreensTimeout": 3600.0, "pauseCompositorOnStandby": false }
```

The room setup cannot be completed with the null driver and keeps taking focus. Instead, write
`<Steam>/config/chaperone_info.vrchap` by hand. It needs one universe with the null driver's universe
ID (printed as "chaperone universe N" in `logs/vrserver.txt`), a play area, and
`"standing": { "translation": [0, 1.7, 0], "yaw": 0 }` to put the floor 1.7 m below the head.

The `power` settings keep SteamVR from putting the motionless headset into standby, which would take
the focus away from the game after about ten seconds. Frame timing is not meaningful with the null
driver.

Remove these settings before using a real headset again.

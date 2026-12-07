# Input

All VR input goes through `Xr.input`. `Gdx.input` is not used for VR devices.

## Poses

Each hand has two poses. The grip pose sits where the hand holds the controller; use it to place a
model in the hand. The aim pose points forward from the controller; use it for rays and pointing.

```java
XrPose head = Xr.input.getHeadPose();
XrPose grip = Xr.input.getGripPose(XrHand.LEFT);
XrPose aim = Xr.input.getAimPose(XrHand.RIGHT);
```

Poses are in the reference space chosen in the configuration. The returned objects are reused every
frame, so copy them with `XrPose.set` if you need to keep a value. `XrInput` never allocates.

## Buttons and axes

```java
boolean active = Xr.input.isControllerActive(XrHand.RIGHT);
boolean jump = Xr.input.isButtonJustPressed(XrHand.RIGHT, XrButton.A);
float trigger = Xr.input.getTrigger(XrHand.RIGHT);   // 0 to 1
float squeeze = Xr.input.getSqueeze(XrHand.LEFT);    // 0 to 1
Vector2 stick = Xr.input.getThumbstick(XrHand.LEFT, tmp);
```

`XrButton.TRIGGER` and `XrButton.SQUEEZE` turn the analog values into buttons. They count as pressed
above 0.55 and as released below 0.45, so a click feels the same on every controller.

Input is only delivered while the session has focus. When the system menu is open, all buttons read
as released and the controllers as inactive.

Both backends bind the same actions to these interaction profiles:

| Profile | Notes |
|---|---|
| `oculus/touch_controller` | Quest standalone, Meta Horizon Link and Steam Link. X, Y and Menu on the left, A and B on the right. |
| `valve/index_controller` | Desktop only. A and B on the left controller are reported as X and Y. |
| `khr/simple_controller` | Fallback with select (full trigger press), menu, poses and haptics. |

Runtimes may reserve some buttons. On SteamVR, for example, the left Menu button opens the SteamVR
dashboard and never reaches the game.

## Haptics

```java
Xr.input.vibrate(XrHand.RIGHT, 0.5f, 0.1f, 0f); // amplitude, seconds, frequency in Hz
Xr.input.stopVibration(XrHand.RIGHT);
```

A duration of 0 gives the shortest pulse the runtime supports, a frequency of 0 uses the runtime's
default. On the Quest, call both methods from the listener (the render thread).

## Hand tracking

Enable it in the configuration:

```java
config.setHandTracking(true);
```

On the Quest the manifest also needs:

```xml
<uses-permission android:name="com.oculus.permission.HAND_TRACKING" />
<uses-feature android:name="oculus.software.handtracking" android:required="false" />
```

Without the permission, hand tracking stays off and a message is logged. Hands are tracked when the
controllers are put down. `isHandTracked` tells you whether a hand is
currently visible, and `getJointPose` and `getJointRadius` give you the 26 joints defined by OpenXR
(palm, wrist and the finger joints).

```java
if (Xr.input.isHandTracked(XrHand.RIGHT)) {
    XrPose tip = Xr.input.getJointPose(XrHand.RIGHT, XrHandJoint.INDEX_TIP);
}
```

Some runtimes also expose a tracked hand as a simple controller, with the aim pose along the hand
and a pinch as the select button. In that case code written for the aim ray and the trigger works
with hands too.

On the desktop, hand tracking works over Meta Horizon Link once the developer runtime features are
enabled (see [Desktop backend](desktop.md)). Steam Link only simulates hands from the controllers.
gdx-xr asks for optically tracked hands only, so on Steam Link hands always read as not tracked.

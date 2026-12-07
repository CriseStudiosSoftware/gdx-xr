# UI panels

`XrUiPanel` shows a Scene2D `Stage` on a flat panel in the world. The stage is drawn into a
`FrameBuffer`, which is then rendered on a quad. `XrUiPanelInput` connects the panel to `Xr.input`
with one pointer per hand.

```java
Skin skin = XrUiSkins.createBasic(2f);          // small skin built in code, or load your own
XrUiPanel panel = new XrUiPanel(720, 560, 0.6f); // 720 x 560 pixels, 0.6 m wide
XrUiPanelInput panelInput = new XrUiPanelInput(panel);

panel.getStage().addActor(table);
panel.place(position, headPosition);            // upright, facing the player
```

Each frame, update the input before your game logic and redraw the panel afterwards. Then draw it like
any other model:

```java
@Override
public void render () {
    panelInput.update();
    if (!panelInput.isPointing(XrHand.RIGHT)) {
        // The right hand is not on the panel, so the game may use its trigger.
    }
    panel.update(Gdx.graphics.getDeltaTime());
}

@Override
public void renderEye (PerspectiveCamera camera, int eye) {
    batch.begin(camera);
    panel.render(batch);
    batch.end();
}
```

`update()` binds its own framebuffer. Call it from `render()`, never while an eye is being drawn.
Panels work with and without multiview.

## Interaction

With controllers, the aim ray points at the panel and the trigger clicks. A short vibration confirms
each press. With tracked hands, you can either pinch while pointing at the panel or touch it directly
with the tip of your index finger.

A press has to start on the panel. While it is held, the pointer stays captured, so a slider keeps
following the ray even when it leaves the panel. If the controller is lost or the app loses focus,
the press is cancelled.

Each pointer shows a small cursor dot. Scene2D hover styles ("over" drawables) depend on libGDX's
mouse handling, which is only active on the desktop backend. On the Quest, rely on the cursor dot and
the "down" style.

`getRayDistance(hand)` returns the distance from the controller to the panel, which is useful to
shorten a drawn ray. For custom input, `raycast` and `project` return an `XrPanelHit`, and
`updatePointer(pointer, over, x, y, pressed)` feeds a pointer directly.

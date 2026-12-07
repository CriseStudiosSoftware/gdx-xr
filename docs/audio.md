# Audio

`Gdx.audio` works as usual: OpenAL on the desktop, SoundPool and MediaPlayer on the Quest. On the
Quest it can be turned off with `XrAndroidApplicationConfiguration.setUseAudio(false)`.

## Positional sound

libGDX has no 3D audio. `XrSpatialSound` calculates stereo pan and volume from the head pose and the
position of the sound. Volume falls off with distance, and sounds behind the player are slightly
quieter.

```java
XrSpatialSound spatial = new XrSpatialSound();

// One-shot sound at a position
spatial.play(popSound, orb.position, 0.8f);

// Long or moving sounds: update them every frame
long id = spatial.play(engineSound, car.position, 1f);
spatial.update(engineSound, id, car.position, 1f);
```

Use mono files, because OpenAL only pans mono sources. The effect is limited to left/right and
distance. There is no HRTF and no height information.

## Output device on the desktop

SteamVR makes the headset the default playback device in Windows. Meta Horizon Link does not, so with
the Meta runtime the desktop backend switches `Gdx.audio` to the "Oculus Virtual Audio Device" at
startup. To pick another device, pass part of its name, or `null` to keep the system default:

```java
config.setVrAudioOutputDevice("Headphones");
```

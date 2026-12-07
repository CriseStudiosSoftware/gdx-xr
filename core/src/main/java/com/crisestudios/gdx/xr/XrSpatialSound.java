package com.crisestudios.gdx.xr;

import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;

/**
 * Simple head-relative positional audio on top of the plain libGDX {@link Sound} API. libGDX has no 3D
 * audio, so a world position is mapped to stereo pan and volume from the current head pose:
 * <ul>
 * <li>pan follows the direction of the source relative to the head (left/right), up to {@link #maxPan};</li>
 * <li>volume falls off with distance (inverse distance clamped, like OpenAL's default model);</li>
 * <li>sources behind the listener are slightly muffled by {@link #rearAttenuation}.</li>
 * </ul>
 * For sounds whose source moves or that play for a while, call {@link #update} every frame so pan and
 * volume follow the head. Stereo panning only works with <b>mono</b> sounds on desktop (OpenAL).
 * <p>
 * Instances are cheap and allocation-free after construction; use one per thread (usually just one).
 */
public class XrSpatialSound {

	/** Distance in meters up to which a sound plays at full volume. Default 1 m. */
	public float referenceDistance = 1f;

	/** How fast the volume falls off beyond {@link #referenceDistance}; 0 disables attenuation. Default 1. */
	public float rolloff = 1f;

	/** Pan for a source exactly to the side (|pan| at 90°), between 0 and 1. Default 0.8. */
	public float maxPan = 0.8f;

	/** Volume reduction for a source directly behind the listener, between 0 and 1. Default 0.3. */
	public float rearAttenuation = 0.3f;

	/** Pan (-1 = left, 1 = right) computed by the last {@link #compute} call. */
	public float pan;

	/** Volume (0..1) computed by the last {@link #compute} call. */
	public float volume;

	private final Vector3 local = new Vector3();
	private final Quaternion inverse = new Quaternion();

	/**
	 * Computes {@link #pan} and {@link #volume} for a source as heard from {@code head}. If the head pose
	 * is not valid the source is treated as centered at reference distance.
	 *
	 * @param head       listener pose (usually {@link XrInput#getHeadPose()})
	 * @param source     source position in tracking space (meters)
	 * @param baseVolume volume at or below the reference distance, 0..1
	 * @return this, for chaining
	 */
	public XrSpatialSound compute (XrPose head, Vector3 source, float baseVolume) {
		pan = 0f;
		volume = MathUtils.clamp(baseVolume, 0f, 1f);
		if (!head.positionValid) return this;

		local.set(source).sub(head.position);
		float distance = local.len();
		if (distance < 1e-4f) return this;

		if (referenceDistance > 0f && distance > referenceDistance) {
			volume *= referenceDistance / (referenceDistance + rolloff * (distance - referenceDistance));
		}
		if (head.orientationValid) {
			// into head space: +X right, +Y up, -Z forward
			inverse.set(head.orientation).conjugate().transform(local);
			pan = MathUtils.clamp(local.x / distance, -1f, 1f) * maxPan;
			if (local.z > 0f) volume *= 1f - rearAttenuation * (local.z / distance);
		}
		return this;
	}

	/**
	 * Plays {@code sound} as if it came from {@code position}, heard from the current head pose
	 * ({@code Xr.input}).
	 *
	 * @param sound    a loaded sound (mono for panning on desktop)
	 * @param position source position in tracking space
	 * @param volume   volume at or below the reference distance, 0..1
	 * @param pitch    pitch multiplier, 0.5..2 (1 = unchanged)
	 * @return the sound id from {@link Sound#play(float, float, float)}, -1 on failure
	 */
	public long play (Sound sound, Vector3 position, float volume, float pitch) {
		compute(Xr.input.getHeadPose(), position, volume);
		return sound.play(this.volume, pitch, pan);
	}

	/**
	 * Same as {@link #play(Sound, Vector3, float, float)} with pitch 1.
	 *
	 * @param sound    a loaded sound
	 * @param position source position in tracking space
	 * @param volume   volume at or below the reference distance, 0..1
	 * @return the sound id, -1 on failure
	 */
	public long play (Sound sound, Vector3 position, float volume) {
		return play(sound, position, volume, 1f);
	}

	/**
	 * Re-applies pan and volume to a playing sound instance, e.g. every frame for a looping or moving
	 * source.
	 *
	 * @param sound    the sound that returned {@code id}
	 * @param id       sound instance id from {@link #play}
	 * @param position current source position in tracking space
	 * @param volume   volume at or below the reference distance, 0..1
	 */
	public void update (Sound sound, long id, Vector3 position, float volume) {
		if (id == -1) return;
		compute(Xr.input.getHeadPose(), position, volume);
		sound.setPan(id, pan, this.volume);
	}
}

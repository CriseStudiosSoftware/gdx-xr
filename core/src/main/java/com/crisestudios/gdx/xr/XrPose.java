package com.crisestudios.gdx.xr;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;

/**
 * A tracked position and orientation in tracking space (right-handed, Y up, meters). Mutable and
 * reusable to avoid per-frame allocations.
 */
public class XrPose {

	/** Position in meters. */
	public final Vector3 position = new Vector3();

	/** Orientation; identity looks down -Z with +Y up. */
	public final Quaternion orientation = new Quaternion();

	/** {@code true} if {@link #position} holds valid data this frame. */
	public boolean positionValid;

	/** {@code true} if {@link #orientation} holds valid data this frame. */
	public boolean orientationValid;

	/** Creates an invalid identity pose. */
	public XrPose () {
	}

	/**
	 * Copies another pose including its validity flags.
	 *
	 * @param other pose to copy
	 * @return this pose, for chaining
	 */
	public XrPose set (XrPose other) {
		position.set(other.position);
		orientation.set(other.orientation);
		positionValid = other.positionValid;
		orientationValid = other.orientationValid;
		return this;
	}

	/**
	 * Sets position and orientation and marks both as valid.
	 *
	 * @param position    position in meters
	 * @param orientation orientation
	 * @return this pose, for chaining
	 */
	public XrPose set (Vector3 position, Quaternion orientation) {
		this.position.set(position);
		this.orientation.set(orientation);
		positionValid = true;
		orientationValid = true;
		return this;
	}

	/** @return {@code true} if both position and orientation are valid */
	public boolean isValid () {
		return positionValid && orientationValid;
	}

	/**
	 * Writes this pose as a rigid transform (rotation then translation, i.e. local-to-tracking-space).
	 *
	 * @param out matrix receiving the transform
	 * @return {@code out}, for chaining
	 */
	public Matrix4 toMatrix (Matrix4 out) {
		return out.set(position, orientation);
	}

	@Override
	public String toString () {
		return "XrPose[" + position + ", " + orientation + ", valid=" + positionValid + "/" + orientationValid + "]";
	}
}

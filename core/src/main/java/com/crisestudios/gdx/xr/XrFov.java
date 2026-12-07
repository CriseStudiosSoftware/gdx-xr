package com.crisestudios.gdx.xr;

/**
 * Field of view of one eye as four half-angles in radians, with OpenXR {@code XrFovf} semantics:
 * {@link #angleLeft} and {@link #angleDown} are usually negative, {@link #angleRight} and
 * {@link #angleUp} positive. The angles may be asymmetric.
 */
public class XrFov {

	/** Angle of the left frustum edge, radians (usually negative). */
	public float angleLeft;
	/** Angle of the right frustum edge, radians (usually positive). */
	public float angleRight;
	/** Angle of the top frustum edge, radians (usually positive). */
	public float angleUp;
	/** Angle of the bottom frustum edge, radians (usually negative). */
	public float angleDown;

	/** Creates a 90° symmetric field of view. */
	public XrFov () {
		this(-0.7853982f, 0.7853982f, 0.7853982f, -0.7853982f);
	}

	/**
	 * @param angleLeft  left edge angle in radians
	 * @param angleRight right edge angle in radians
	 * @param angleUp    top edge angle in radians
	 * @param angleDown  bottom edge angle in radians
	 */
	public XrFov (float angleLeft, float angleRight, float angleUp, float angleDown) {
		this.angleLeft = angleLeft;
		this.angleRight = angleRight;
		this.angleUp = angleUp;
		this.angleDown = angleDown;
	}

	/**
	 * @param angleLeft  left edge angle in radians
	 * @param angleRight right edge angle in radians
	 * @param angleUp    top edge angle in radians
	 * @param angleDown  bottom edge angle in radians
	 * @return this, for chaining
	 */
	public XrFov set (float angleLeft, float angleRight, float angleUp, float angleDown) {
		this.angleLeft = angleLeft;
		this.angleRight = angleRight;
		this.angleUp = angleUp;
		this.angleDown = angleDown;
		return this;
	}

	/**
	 * @param other field of view to copy
	 * @return this, for chaining
	 */
	public XrFov set (XrFov other) {
		return set(other.angleLeft, other.angleRight, other.angleUp, other.angleDown);
	}

	/** @return total vertical field of view in degrees */
	public float getVerticalDegrees () {
		return (float)Math.toDegrees(angleUp - angleDown);
	}

	@Override
	public String toString () {
		return "XrFov[l=" + angleLeft + ", r=" + angleRight + ", u=" + angleUp + ", d=" + angleDown + "]";
	}
}

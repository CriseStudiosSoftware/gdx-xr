package com.crisestudios.gdx.xr;

/**
 * The camera passed to {@link XrMultiviewListener#renderEyes(XrStereoCamera)}: one camera covering
 * both eyes plus the two exact eye cameras.
 * <p>
 * As a camera it sits between the eyes, looks where the left eye looks and uses the union of both eyes'
 * fields of view, so its {@code position}, {@code combined} and {@code frustum} work for sorting and
 * conservative culling. Multiview shaders ({@link XrMultiviewShader}) read the exact per-eye matrices
 * from {@link #getEye(int)}.
 */
public class XrStereoCamera extends XrEyeCamera {

	private final XrEyeCamera[] eyes;

	/**
	 * @param left  the left eye camera (updated by the backend every frame)
	 * @param right the right eye camera
	 */
	public XrStereoCamera (XrEyeCamera left, XrEyeCamera right) {
		super(left.viewportWidth, left.viewportHeight);
		eyes = new XrEyeCamera[] {left, right};
	}

	/**
	 * @param eyeIndex {@code 0} = left, {@code 1} = right
	 * @return the eye camera; its {@code combined} matrix is that eye's view-projection
	 */
	public XrEyeCamera getEye (int eyeIndex) {
		return eyes[eyeIndex];
	}

	/** Recomputes this camera from the two eye cameras (call after they were updated). Does not allocate. */
	public void updateFromEyes () {
		XrEyeCamera left = eyes[0], right = eyes[1];
		position.set(left.position).add(right.position).scl(0.5f);
		direction.set(left.direction);
		up.set(left.up);
		near = left.near;
		far = left.far;
		viewportWidth = left.viewportWidth;
		viewportHeight = left.viewportHeight;
		fov.set(Math.min(left.fov.angleLeft, right.fov.angleLeft), Math.max(left.fov.angleRight, right.fov.angleRight),
			Math.max(left.fov.angleUp, right.fov.angleUp), Math.min(left.fov.angleDown, right.fov.angleDown));
		fieldOfView = fov.getVerticalDegrees();
		update();
	}
}

package com.crisestudios.gdx.xr;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;

/**
 * A {@link PerspectiveCamera} for one eye of a headset. OpenXR reports a per-eye pose and a
 * possibly asymmetric field of view; this camera builds an off-axis projection from the four
 * {@link XrFov} angles instead of the symmetric {@code fieldOfView}/aspect projection.
 * <p>
 * Backends call {@link #setFromView(XrPose, XrFov)} once per eye per frame. The standard
 * {@link #position}, {@link #direction} and {@link #up} fields are kept in sync with the pose, and
 * {@link #fieldOfView} is set to the total vertical angle, so existing libGDX code that reads them
 * keeps working. {@link #near} and {@link #far} remain freely configurable.
 */
public class XrEyeCamera extends PerspectiveCamera {

	/** The current eye field of view. Call {@link #update()} after changing it directly. */
	public final XrFov fov = new XrFov();

	private final Vector3 tmp = new Vector3();

	/**
	 * Creates an eye camera with a 90° symmetric field of view, near = 0.05 m and far = 1000 m.
	 *
	 * @param viewportWidth  eye swapchain width in pixels
	 * @param viewportHeight eye swapchain height in pixels
	 */
	public XrEyeCamera (float viewportWidth, float viewportHeight) {
		this.viewportWidth = viewportWidth;
		this.viewportHeight = viewportHeight;
		this.near = 0.05f;
		this.far = 1000f;
		this.fieldOfView = fov.getVerticalDegrees();
		updateMatrices(true);
	}

	/**
	 * Positions and orients the camera from an eye pose, sets the field of view and calls
	 * {@link #update()}. Does not allocate.
	 *
	 * @param eyePose eye pose in world space
	 * @param eyeFov  eye field of view
	 */
	public void setFromView (XrPose eyePose, XrFov eyeFov) {
		position.set(eyePose.position);
		direction.set(0f, 0f, -1f).mul(eyePose.orientation);
		up.set(0f, 1f, 0f).mul(eyePose.orientation);
		fov.set(eyeFov);
		fieldOfView = fov.getVerticalDegrees();
		update();
	}

	/**
	 * Recomputes the matrices. Unlike {@link PerspectiveCamera#update(boolean)} the projection is
	 * built from the four {@link #fov} angles (off-axis frustum); {@link #fieldOfView} and the
	 * viewport aspect are ignored for the projection.
	 */
	@Override
	public void update (boolean updateFrustum) {
		updateMatrices(updateFrustum);
	}

	private void updateMatrices (boolean updateFrustum) {
		float n = Math.abs(near);
		float f = Math.abs(far);
		float left = n * (float)Math.tan(fov.angleLeft);
		float right = n * (float)Math.tan(fov.angleRight);
		float top = n * (float)Math.tan(fov.angleUp);
		float bottom = n * (float)Math.tan(fov.angleDown);
		projection.setToProjection(left, right, bottom, top, n, f);
		view.setToLookAt(position, tmp.set(position).add(direction), up);
		combined.set(projection).mul(view);

		if (updateFrustum) {
			invProjectionView.set(combined).inv();
			frustum.update(invProjectionView);
		}
	}
}

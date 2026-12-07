package com.crisestudios.gdx.xr;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;

/**
 * Geometry of a flat rectangular panel in the world and the result of hitting it with a ray or a point
 * (e.g. a fingertip). GL-free and allocation-free.
 * <p>
 * The panel lies in its local XY plane, centered at the origin, with its front facing local +Z.
 * Panel pixel coordinates have their origin at the <b>top left</b> (x right, y down).
 */
public class XrPanelHit {

	/** Distance along the ray to the hit point (meters); for {@link #point} the signed distance in front of the panel. */
	public float distance;
	/** Hit position in panel pixels, origin top left, y down. May lie outside the panel if {@link #inside} is false. */
	public float pixelX, pixelY;
	/** {@code true} if the hit lies within the panel rectangle. */
	public boolean inside;
	/** {@code true} if the ray origin or point is on the front side (+Z) of the panel. */
	public boolean front;
	/** Hit position in world space. */
	public final Vector3 position = new Vector3();

	private final Vector3 origin = new Vector3(), direction = new Vector3();

	/**
	 * Intersects a ray with the panel plane.
	 *
	 * @param ray          ray in world space (direction need not be normalized for the hit test, but
	 *                     {@link #distance} is only in meters if it is)
	 * @param inverse      inverse of the panel's world transform (no scale)
	 * @param transform    the panel's world transform
	 * @param width        panel width in meters
	 * @param height       panel height in meters
	 * @param pixelWidth   panel width in pixels
	 * @param pixelHeight  panel height in pixels
	 * @return {@code true} if the ray hits the plane in front of its origin (check {@link #inside} for the rectangle)
	 */
	public boolean ray (Ray ray, Matrix4 inverse, Matrix4 transform, float width, float height, int pixelWidth, int pixelHeight) {
		origin.set(ray.origin).mul(inverse);
		direction.set(ray.direction).rot(inverse);
		front = origin.z >= 0f;
		if (Math.abs(direction.z) < 1e-6f) return inside = false;
		float t = -origin.z / direction.z;
		if (t < 0f) return inside = false;
		origin.mulAdd(direction, t);
		distance = t;
		setPixels(origin.x, origin.y, width, height, pixelWidth, pixelHeight);
		position.set(origin).mul(transform);
		return true;
	}

	/**
	 * Projects a point (e.g. a fingertip) onto the panel. {@link #distance} becomes the signed distance
	 * in front of the panel (negative = behind it).
	 *
	 * @param point       point in world space
	 * @param inverse     inverse of the panel's world transform (no scale)
	 * @param transform   the panel's world transform
	 * @param width       panel width in meters
	 * @param height      panel height in meters
	 * @param pixelWidth  panel width in pixels
	 * @param pixelHeight panel height in pixels
	 */
	public void point (Vector3 point, Matrix4 inverse, Matrix4 transform, float width, float height, int pixelWidth,
		int pixelHeight) {
		origin.set(point).mul(inverse);
		distance = origin.z;
		front = origin.z >= 0f;
		setPixels(origin.x, origin.y, width, height, pixelWidth, pixelHeight);
		position.set(origin.x, origin.y, 0f).mul(transform);
	}

	private void setPixels (float localX, float localY, float width, float height, int pixelWidth, int pixelHeight) {
		inside = Math.abs(localX) <= width / 2f && Math.abs(localY) <= height / 2f;
		pixelX = (localX / width + 0.5f) * pixelWidth;
		pixelY = (0.5f - localY / height) * pixelHeight;
	}
}

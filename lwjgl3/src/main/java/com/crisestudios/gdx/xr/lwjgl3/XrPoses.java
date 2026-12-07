package com.crisestudios.gdx.xr.lwjgl3;

import static com.crisestudios.gdx.xr.lwjgl3.XrResults.check;
import static org.lwjgl.openxr.XR10.XR_SPACE_LOCATION_ORIENTATION_VALID_BIT;
import static org.lwjgl.openxr.XR10.XR_SPACE_LOCATION_POSITION_VALID_BIT;
import static org.lwjgl.openxr.XR10.xrLocateSpace;
import static org.lwjgl.system.MemoryUtil.memGetFloat;

import com.crisestudios.gdx.xr.XrPose;
import org.lwjgl.openxr.XrPosef;
import org.lwjgl.openxr.XrQuaternionf;
import org.lwjgl.openxr.XrSpace;
import org.lwjgl.openxr.XrSpaceLocation;
import org.lwjgl.openxr.XrVector3f;

/** Allocation-free conversion of OpenXR poses into {@link XrPose}. */
final class XrPoses {

	private XrPoses () {
	}

	/**
	 * Reads an {@code XrPosef} from native memory and marks the pose valid.
	 *
	 * @param poseAddress address of an {@code XrPosef}
	 * @param out         receives position and orientation
	 */
	static void read (long poseAddress, XrPose out) {
		long q = poseAddress + XrPosef.ORIENTATION;
		long p = poseAddress + XrPosef.POSITION;
		out.orientation.set(memGetFloat(q + XrQuaternionf.X), memGetFloat(q + XrQuaternionf.Y), memGetFloat(q + XrQuaternionf.Z),
			memGetFloat(q + XrQuaternionf.W));
		out.position.set(memGetFloat(p + XrVector3f.X), memGetFloat(p + XrVector3f.Y), memGetFloat(p + XrVector3f.Z));
		out.positionValid = true;
		out.orientationValid = true;
	}

	/**
	 * Locates {@code space} in {@code baseSpace} and writes the pose and validity flags to {@code out}.
	 *
	 * @param space     space to locate
	 * @param baseSpace reference space
	 * @param time      OpenXR time
	 * @param location  reusable location struct
	 * @param out       receives the pose
	 */
	static void locate (XrSpace space, XrSpace baseSpace, long time, XrSpaceLocation location, XrPose out) {
		check(xrLocateSpace(space, baseSpace, time, location), "xrLocateSpace");
		long flags = location.locationFlags();
		read(location.address() + XrSpaceLocation.POSE, out);
		out.orientationValid = (flags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) != 0;
		out.positionValid = (flags & XR_SPACE_LOCATION_POSITION_VALID_BIT) != 0;
	}
}

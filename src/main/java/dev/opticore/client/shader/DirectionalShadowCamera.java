package dev.opticore.client.shader;

/**
 * Builds a stable orthographic camera for a directional-light shadow map.
 *
 * <p>The light direction points from the shaded scene toward the light.
 * The camera is centered on a world-space focus point and snapped to shadow
 * texels to reduce sub-texel shadow swimming. This class only creates matrices;
 * it does not infer Minecraft's sun direction or render any world geometry.</p>
 */
public final class DirectionalShadowCamera {
    private DirectionalShadowCamera() {}

    public record Camera(float[] viewMatrix, float[] projectionMatrix,
                         float[] viewProjectionMatrix, double centerX,
                         double centerY, double centerZ, double worldUnitsPerTexel) {
        public Camera {
            viewMatrix = viewMatrix.clone();
            projectionMatrix = projectionMatrix.clone();
            viewProjectionMatrix = viewProjectionMatrix.clone();
        }
        @Override public float[] viewMatrix() { return viewMatrix.clone(); }
        @Override public float[] projectionMatrix() { return projectionMatrix.clone(); }
        @Override public float[] viewProjectionMatrix() { return viewProjectionMatrix.clone(); }
    }

    /**
     * @param center world-space focus point, normally the camera position
     * @param lightDirection direction from the scene toward the directional light
     * @param halfExtent half-width/height of the square shadow coverage
     * @param near positive near plane distance
     * @param far far plane distance, greater than near
     * @param resolution shadow map width and height in texels
     */
    public static Camera create(double centerX, double centerY, double centerZ,
                                double lightX, double lightY, double lightZ,
                                double halfExtent, double near, double far, int resolution) {
        finite(centerX, centerY, centerZ, lightX, lightY, lightZ, halfExtent, near, far);
        if (!(halfExtent > 0.0) || !(near > 0.0) || !(far > near)
                || resolution < 1 || resolution > 8192) {
            throw new IllegalArgumentException("Invalid directional shadow camera bounds");
        }

        double lightLength = Math.hypot(Math.hypot(lightX, lightY), lightZ);
        if (lightLength < 1.0e-12) throw new IllegalArgumentException("Light direction is degenerate");
        lightX /= lightLength;
        lightY /= lightLength;
        lightZ /= lightLength;

        // Camera looks opposite the direction toward the light.
        double forwardX = -lightX, forwardY = -lightY, forwardZ = -lightZ;
        double upX = 0.0;
        double upY = Math.abs(forwardY) > 0.95 ? 0.0 : 1.0;
        double upZ = Math.abs(forwardY) > 0.95 ? 1.0 : 0.0;

        double rightX = forwardY * upZ - forwardZ * upY;
        double rightY = forwardZ * upX - forwardX * upZ;
        double rightZ = forwardX * upY - forwardY * upX;
        double rightLength = Math.hypot(Math.hypot(rightX, rightY), rightZ);
        if (!Double.isFinite(rightLength) || rightLength < 1.0e-12)
            throw new IllegalArgumentException("Unable to construct directional shadow camera basis");
        rightX /= rightLength; rightY /= rightLength; rightZ /= rightLength;

        double trueUpX = rightY * forwardZ - rightZ * forwardY;
        double trueUpY = rightZ * forwardX - rightX * forwardZ;
        double trueUpZ = rightX * forwardY - rightY * forwardX;

        double texel = (2.0 * halfExtent) / resolution;
        if (!Double.isFinite(texel) || texel <= 0.0)
            throw new IllegalArgumentException("Shadow texel size is outside the supported range");
        double rightCoordinate = dot(centerX, centerY, centerZ, rightX, rightY, rightZ);
        double upCoordinate = dot(centerX, centerY, centerZ, trueUpX, trueUpY, trueUpZ);
        double snappedRight = Math.floor(rightCoordinate / texel + 0.5) * texel;
        double snappedUp = Math.floor(upCoordinate / texel + 0.5) * texel;
        double shiftRight = snappedRight - rightCoordinate;
        double shiftUp = snappedUp - upCoordinate;

        double snappedX = centerX + rightX * shiftRight + trueUpX * shiftUp;
        double snappedY = centerY + rightY * shiftRight + trueUpY * shiftUp;
        double snappedZ = centerZ + rightZ * shiftRight + trueUpZ * shiftUp;

        // Center the focus point in the depth interval so bounds can extend
        // both toward and away from the light without wasting half the range.
        double distance = near + (far - near) * 0.5;
        float[] view = ShadowCameraMatrices.lookAt(
                snappedX + lightX * distance, snappedY + lightY * distance, snappedZ + lightZ * distance,
                snappedX, snappedY, snappedZ, upX, upY, upZ);
        float[] projection = ShadowCameraMatrices.orthographic(
                -halfExtent, halfExtent, -halfExtent, halfExtent, near, far);
        float[] viewProjection = ShadowCameraMatrices.multiply(projection, view);
        requireFinite(view, "view");
        requireFinite(projection, "projection");
        requireFinite(viewProjection, "view-projection");
        if (!Double.isFinite(snappedX) || !Double.isFinite(snappedY) || !Double.isFinite(snappedZ))
            throw new IllegalArgumentException("Snapped shadow camera position is outside the supported range");
        return new Camera(view, projection, viewProjection,
                snappedX, snappedY, snappedZ, texel);
    }


    /**
     * View matrix for positions measured from a reference point instead of from the world origin.
     *
     * <p>{@link Camera#viewMatrix()} carries the eye's absolute world translation, so it only works for
     * absolute coordinates (and loses precision far from the origin). Rendering and sampling both work
     * with small camera-relative numbers, so they need this form. The snapped centre is always the
     * look-at target, which sits at (0, 0, -mid) in view space; the rotation is unchanged. A reference
     * other than the snapped centre (normally the real player camera, which differs from it by less
     * than a texel in the map plane) only adds the rotated offset to that translation.</p>
     *
     * @param near the near plane the camera was created with
     * @param far the far plane the camera was created with
     */
    public static float[] viewRelativeTo(Camera camera, double near, double far,
                                         double referenceX, double referenceY, double referenceZ) {
        finite(near, far, referenceX, referenceY, referenceZ);
        if (!(near > 0.0) || !(far > near)) throw new IllegalArgumentException("Invalid near/far planes");
        float[] view = camera.viewMatrix();
        double offsetX = referenceX - camera.centerX();
        double offsetY = referenceY - camera.centerY();
        double offsetZ = referenceZ - camera.centerZ();
        double mid = near + (far - near) * 0.5;
        // translation = R * offset + (0, 0, -mid); R is column-major so element (row, column) is view[column * 4 + row]
        view[12] = (float) (view[0] * offsetX + view[4] * offsetY + view[8] * offsetZ);
        view[13] = (float) (view[1] * offsetX + view[5] * offsetY + view[9] * offsetZ);
        view[14] = (float) (view[2] * offsetX + view[6] * offsetY + view[10] * offsetZ - mid);
        requireFinite(view, "relative view");
        return view;
    }

    private static double dot(double ax, double ay, double az, double bx, double by, double bz) {
        return ax * bx + ay * by + az * bz;
    }
    private static void requireFinite(float[] matrix, String label) {
        for (float value : matrix) if (!Float.isFinite(value))
            throw new IllegalArgumentException("Directional shadow " + label + " matrix exceeds float range");
    }
    private static void finite(double... values) {
        for (double value : values) if (!Double.isFinite(value))
            throw new IllegalArgumentException("Directional shadow camera values must be finite");
    }
}

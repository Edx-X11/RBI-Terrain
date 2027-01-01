// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

/** Where you look from: a point on the land, and how far, how high and which way round it you are. */
final class Camera {
    /** The point looked at, in metres: x east, y up, z south. */
    double x, y, z;
    /** Which way round (0 looks north), and how far above level, in degrees. */
    double yaw = 20, pitch = 32;
    double distance = 1000;
    static final double FIELD = 42;

    Camera copy() {
        Camera c = new Camera();
        c.x = x;
        c.y = y;
        c.z = z;
        c.yaw = yaw;
        c.pitch = pitch;
        c.distance = distance;
        return c;
    }

    void orbit(double dYaw, double dPitch) {
        yaw = (yaw + dYaw) % 360;
        pitch = Math.max(2, Math.min(89.5, pitch + dPitch));
    }

    /** Slides along the ground, `right` and `ahead` being parts of the distance away. */
    void slide(double right, double ahead) {
        double a = Math.toRadians(yaw);
        x += (Math.cos(a) * right - Math.sin(a) * ahead) * distance;
        z += (-Math.sin(a) * right - Math.cos(a) * ahead) * distance;
    }

    void zoom(double k, double least, double most) { distance = Math.max(least, Math.min(most, distance * k)); }

    double[] position() {
        double a = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new double[] { x + Math.sin(a) * Math.cos(p) * distance, y + Math.sin(p) * distance, z + Math.cos(a) * Math.cos(p) * distance };
    }
}

package subvoid.editor;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import subvoid.api.BlockKey;

/** A point of view. Yaw 0 looks south and grows clockwise, and pitch grows downward, as in Minecraft. */
final class Camera {
    private static final float NEAR = 0.05f, FAR = 1500;
    final Vector3f eye = new Vector3f();
    float yaw, pitch, fieldOfView = 70;

    Vector3f forward() {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new Vector3f((float) (-Math.sin(y) * Math.cos(p)), (float) -Math.sin(p), (float) (Math.cos(y) * Math.cos(p)));
    }

    Vector3f right() {
        double y = Math.toRadians(yaw);
        return new Vector3f((float) -Math.cos(y), 0, (float) -Math.sin(y));
    }

    void lookAt(Vector3f target) {
        Vector3f d = new Vector3f(target).sub(eye).normalize();
        pitch = (float) Math.toDegrees(-Math.asin(Math.clamp(d.y, -1, 1)));
        if (Math.abs(d.x) + Math.abs(d.z) > 1e-4) yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    /** Backs away from a site until all of it is in view. */
    void frame(BlockKey size, float yaw, float pitch, float fieldOfView) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.fieldOfView = fieldOfView;
        Vector3f middle = new Vector3f(size.x() / 2f, size.y() / 2f, size.z() / 2f);
        eye.set(middle).sub(forward().mul(middle.length() / (float) Math.sin(Math.toRadians(fieldOfView / 2))));
    }

    Matrix4f matrix(float aspect) {
        // A tilted "up" that never lines up with the view, so looking straight down works.
        Vector3f forward = forward(), up = right().cross(forward);
        return new Matrix4f().perspective((float) Math.toRadians(fieldOfView), aspect, NEAR, FAR).lookAlong(forward, up).translate(-eye.x, -eye.y, -eye.z);
    }

    /** Direction through a point on the picture, from -1 to 1 with y upward. */
    Vector3f ray(float x, float y, float aspect) {
        Vector4f far = matrix(aspect).invert().transform(new Vector4f(x, y, 1, 1));
        return new Vector3f(far.x, far.y, far.z).div(far.w).sub(eye).normalize();
    }
}

package android.graphics;
/** Orthographic projection for the score sheet flip. */
public final class Camera {
    private float rotation, saved;
    public void save() { saved=rotation; }
    public void restore() { rotation=saved; }
    public void rotateX(float degrees) { rotation+=degrees; }
    public void getMatrix(Matrix m) { m.setScale(1f,(float)Math.cos(Math.toRadians(rotation))); }
}

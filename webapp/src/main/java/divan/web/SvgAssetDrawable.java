package divan.web;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSObject;

/** Theme-tinted draws of the original SVG assets in the PWA canvas. */
public final class SvgAssetDrawable extends Drawable {
    private final String path;
    private int tint = 0xff000000;
    private int opacity = 255;

    public SvgAssetDrawable(String path) { this.path = path; }

    @Override public void setTint(int color) { tint = color; invalidateSelf(); }
    @Override public void setAlpha(int alpha) { opacity = alpha; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return 24; }
    @Override public int getIntrinsicHeight() { return 24; }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (!bounds.isEmpty()) render(canvas.context(), path, tint, opacity, bounds.left, bounds.top, bounds.width(), bounds.height());
    }

    @JSBody(params = {"canvas", "path", "tint", "opacity", "x", "y", "w", "h"},
            script = "DH.drawPantoVector(canvas,path,tint,opacity,x,y,w,h);")
    private static native void render(JSObject canvas, String path, int tint, int opacity, int x, int y, int w, int h);
}

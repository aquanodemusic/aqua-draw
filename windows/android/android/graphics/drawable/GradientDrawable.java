package android.graphics.drawable;

import android.graphics.*;
public class GradientDrawable extends Drawable {
    public static final int RECTANGLE = 0, OVAL = 1; private int shape, w = -1, h = -1, color, edge; private float line, radius; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public void setShape(int s) { shape = s; } public void setColor(int c) { color = c; invalidateSelf(); } public void setSize(int w, int h) { this.w = w; this.h = h; } public void setStroke(int w, int c) { line = w; edge = c; } public void setCornerRadius(float r) { radius = r; }
    @Override public void draw(Canvas c) {
        RectF r = new RectF(getBounds()); if (line > 0) r.inset(line / 2, line / 2); p.setStyle(Paint.Style.FILL); p.setColor(color); shape(c, r); if (line > 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(line); p.setColor(edge); shape(c, r); }
    }
    private void shape(Canvas c, RectF r) { if (shape == OVAL) c.drawOval(r, p); else c.drawRoundRect(r, radius, radius, p); }
    @Override public int getIntrinsicWidth() { return w; } @Override public int getIntrinsicHeight() { return h; }
    @Override public void setAlpha(int a) {} @Override public void setColorFilter(ColorFilter f) {} @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    public int getShape() { return shape; }
}

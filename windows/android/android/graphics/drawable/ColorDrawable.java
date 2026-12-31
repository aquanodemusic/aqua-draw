package android.graphics.drawable;

import android.graphics.*;
public class ColorDrawable extends Drawable {
    private int c; public ColorDrawable() {} public ColorDrawable(int c) { this.c = c; }
    @Override public void draw(Canvas k) { if (c >>> 24 == 0) return; Paint p = new Paint(); p.setColor(c); k.drawRect(getBounds(), p); }
    public int getColor() { return c; } public void setColor(int c) { this.c = c; invalidateSelf(); }
    @Override public void setAlpha(int a) { c = c & 0xFFFFFF | a << 24; } @Override public void setColorFilter(ColorFilter f) {} @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}

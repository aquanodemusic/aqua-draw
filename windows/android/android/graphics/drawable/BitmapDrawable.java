package android.graphics.drawable;

import android.content.res.Resources;
import android.graphics.*;
public class BitmapDrawable extends Drawable {
    private final Bitmap b; private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
    public BitmapDrawable(Resources r, Bitmap b) { this.b = b; }
    public final Bitmap getBitmap() { return b; }
    @Override public void draw(Canvas c) { if (b != null && !b.isRecycled()) c.drawBitmap(b, null, getBounds(), p); }
    @Override public int getIntrinsicWidth() { return b == null ? -1 : b.getWidth(); } @Override public int getIntrinsicHeight() { return b == null ? -1 : b.getHeight(); }
    @Override public void setAlpha(int a) { p.setAlpha(a); } @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); } @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}

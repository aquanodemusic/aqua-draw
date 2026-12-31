package android.graphics.drawable;

import android.graphics.*;
import android.view.Gravity;
public class LayerDrawable extends Drawable {
    private final Drawable[] d; private final int[][] at;   // width, height, gravity, and the four insets
    public LayerDrawable(Drawable[] d) { this.d = d; at = new int[d.length][]; for (int i = 0; i < d.length; i++) at[i] = new int[]{-1, -1, 0, 0, 0, 0, 0}; }
    public void setLayerSize(int i, int w, int h) { at[i][0] = w; at[i][1] = h; } public void setLayerGravity(int i, int g) { at[i][2] = g; } public void setLayerInset(int i, int l, int t, int r, int b) { at[i][3] = l; at[i][4] = t; at[i][5] = r; at[i][6] = b; }
    @Override public void draw(Canvas c) { for (Drawable x : d) x.draw(c); }
    @Override protected void onBoundsChange(Rect b) { for (int i = 0; i < d.length; i++) { int[] q = at[i]; Rect in = new Rect(b.left + q[3], b.top + q[4], b.right - q[5], b.bottom - q[6]), o = new Rect(); if (q[0] < 0) o.set(in); else Gravity.apply(q[2], q[0], q[1], in, o); d[i].setBounds(o); } }
    @Override public void setAlpha(int a) { for (Drawable x : d) x.setAlpha(a); } @Override public void setColorFilter(ColorFilter f) {} @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}

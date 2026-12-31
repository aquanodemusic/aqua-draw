package android.graphics;

public final class Outline {
    /** The rounded box that has been set, or null. */
    public Rect box; public float radius, alpha = 1;
    public void setEmpty() { box = null; }
    public void setAlpha(float a) { alpha = a; }
    public void setRect(int l, int t, int r, int b) { setRoundRect(l, t, r, b, 0); }
    public void setRoundRect(Rect r, float q) { setRoundRect(r.left, r.top, r.right, r.bottom, q); }
    public void setRoundRect(int l, int t, int r, int b, float q) { if (l >= r || t >= b) { box = null; return; } box = new Rect(l, t, r, b); radius = q; }
}

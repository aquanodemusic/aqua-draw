package android.graphics;

public class RectF {
    public float left, top, right, bottom;
    public RectF() {}
    public RectF(float l, float t, float r, float b) { set(l, t, r, b); }
    public RectF(RectF o) { if (o != null) set(o); }
    public RectF(Rect o) { if (o != null) set(o); }
    public final float width() { return right - left; }
    public final float height() { return bottom - top; }
    public final float centerX() { return (left + right) * .5f; }
    public final float centerY() { return (top + bottom) * .5f; }
    public final boolean isEmpty() { return !(left < right && top < bottom); }
    public void setEmpty() { left = right = top = bottom = 0; }
    public void set(float l, float t, float r, float b) { left = l; top = t; right = r; bottom = b; }
    public void set(RectF o) { set(o.left, o.top, o.right, o.bottom); }
    public void set(Rect o) { set(o.left, o.top, o.right, o.bottom); }
    public void offset(float x, float y) { left += x; right += x; top += y; bottom += y; }
    public void inset(float x, float y) { left += x; right -= x; top += y; bottom -= y; }
    public boolean contains(float x, float y) { return left < right && top < bottom && x >= left && x < right && y >= top && y < bottom; }
    public boolean intersect(RectF o) {
        if (!(left < o.right && o.left < right && top < o.bottom && o.top < bottom)) return false;
        left = Math.max(left, o.left); top = Math.max(top, o.top); right = Math.min(right, o.right); bottom = Math.min(bottom, o.bottom); return true;
    }
    public static boolean intersects(RectF a, RectF b) { return a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom; }
    public void union(float l, float t, float r, float b) {
        if (!(l < r && t < b)) return;
        if (isEmpty()) set(l, t, r, b); else { left = Math.min(left, l); top = Math.min(top, t); right = Math.max(right, r); bottom = Math.max(bottom, b); }
    }
    public void union(RectF o) { union(o.left, o.top, o.right, o.bottom); }
    public void union(float x, float y) {
        if (x < left) left = x; else if (x > right) right = x;
        if (y < top) top = y; else if (y > bottom) bottom = y;
    }
    public void roundOut(Rect o) { o.set((int) Math.floor(left), (int) Math.floor(top), (int) Math.ceil(right), (int) Math.ceil(bottom)); }
    @Override public boolean equals(Object x) { return x instanceof RectF o && o.left == left && o.top == top && o.right == right && o.bottom == bottom; }
    @Override public int hashCode() { return Float.hashCode(left) * 31 + Float.hashCode(top) * 17 + Float.hashCode(right) * 7 + Float.hashCode(bottom); }
    @Override public String toString() { return "RectF(" + left + ", " + top + ", " + right + ", " + bottom + ")"; }
}

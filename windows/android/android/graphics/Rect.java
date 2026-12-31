package android.graphics;

public final class Rect {
    public int left, top, right, bottom;
    public Rect() {}
    public Rect(int l, int t, int r, int b) { set(l, t, r, b); }
    public Rect(Rect o) { if (o != null) set(o.left, o.top, o.right, o.bottom); }
    public int width() { return right - left; }
    public int height() { return bottom - top; }
    public int centerX() { return (left + right) >> 1; }
    public int centerY() { return (top + bottom) >> 1; }
    public float exactCenterX() { return (left + right) * .5f; }
    public float exactCenterY() { return (top + bottom) * .5f; }
    public boolean isEmpty() { return left >= right || top >= bottom; }
    public void setEmpty() { left = right = top = bottom = 0; }
    public void set(int l, int t, int r, int b) { left = l; top = t; right = r; bottom = b; }
    public void set(Rect o) { set(o.left, o.top, o.right, o.bottom); }
    public void offset(int x, int y) { left += x; right += x; top += y; bottom += y; }
    public void inset(int x, int y) { left += x; right -= x; top += y; bottom -= y; }
    public boolean contains(int x, int y) { return left < right && top < bottom && x >= left && x < right && y >= top && y < bottom; }
    public boolean intersect(int l, int t, int r, int b) {
        if (!(left < r && l < right && top < b && t < bottom)) return false;
        left = Math.max(left, l); top = Math.max(top, t); right = Math.min(right, r); bottom = Math.min(bottom, b); return true;
    }
    public boolean intersect(Rect o) { return intersect(o.left, o.top, o.right, o.bottom); }
    public static boolean intersects(Rect a, Rect b) { return a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom; }
    public void union(int l, int t, int r, int b) {
        if (l >= r || t >= b) return;
        if (isEmpty()) set(l, t, r, b); else { left = Math.min(left, l); top = Math.min(top, t); right = Math.max(right, r); bottom = Math.max(bottom, b); }
    }
    public void union(Rect o) { union(o.left, o.top, o.right, o.bottom); }
    @Override public boolean equals(Object x) { return x instanceof Rect o && o.left == left && o.top == top && o.right == right && o.bottom == bottom; }
    @Override public int hashCode() { return ((left * 31 + top) * 31 + right) * 31 + bottom; }
    @Override public String toString() { return "Rect(" + left + ", " + top + " - " + right + ", " + bottom + ")"; }
}

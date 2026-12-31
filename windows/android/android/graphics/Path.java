package android.graphics;

import io.github.humbleui.skija.*;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;
public class Path {
    public enum Direction { CW(PathDirection.CLOCKWISE), CCW(PathDirection.COUNTER_CLOCKWISE); final PathDirection sk; Direction(PathDirection d) { sk = d; } }
    public enum FillType { WINDING(PathFillMode.WINDING), EVEN_ODD(PathFillMode.EVEN_ODD), INVERSE_WINDING(PathFillMode.INVERSE_WINDING), INVERSE_EVEN_ODD(PathFillMode.INVERSE_EVEN_ODD); final PathFillMode sk; FillType(PathFillMode m) { sk = m; } }
    private PathBuilder b; private io.github.humbleui.skija.Path made; private boolean begun; private float sx, sy;
    public Path() { b = new PathBuilder(); }
    public Path(Path o) { b = new PathBuilder(o.sk()); begun = o.begun; sx = o.sx; sy = o.sy; }
    io.github.humbleui.skija.Path sk() { if (made == null) made = b.snapshot(); return made; }
    private PathBuilder on() { made = null; return b; }
    public void set(Path o) { b = new PathBuilder(o.sk()); made = null; begun = o.begun; sx = o.sx; sy = o.sy; }
    public void reset() { PathFillMode m = b.getFillMode(); on().reset(); b.setFillMode(m); begun = false; sx = sy = 0; }
    public void rewind() { on().reset(); begun = false; sx = sy = 0; }
    public boolean isEmpty() { return b.isEmpty(); }
    public void setFillType(FillType t) { on().setFillMode(t.sk); }
    public FillType getFillType() { for (FillType t : FillType.values()) if (t.sk == b.getFillMode()) return t; return FillType.WINDING; }
    public void toggleInverseFillType() { on().toggleInverseFillType(); }
    private void start() { if (!begun) { b.moveTo(sx, sy); begun = true; } }
    public void moveTo(float x, float y) { on().moveTo(x, y); begun = true; sx = x; sy = y; }
    public void lineTo(float x, float y) { on(); start(); b.lineTo(x, y); }
    public void quadTo(float a, float c, float x, float y) { on(); start(); b.quadTo(a, c, x, y); }
    public void cubicTo(float a, float c, float d, float e, float x, float y) { on(); start(); b.cubicTo(a, c, d, e, x, y); }
    public void arcTo(RectF r, float from, float by) { on(); boolean first = !begun; begun = true; b.arcTo(rect(r), from, by, first); }
    public void close() { if (!begun) return; on().closePath(); begun = false; }
    static Rect rect(RectF r) { return new Rect(Math.min(r.left, r.right), Math.min(r.top, r.bottom), Math.max(r.left, r.right), Math.max(r.top, r.bottom)); }
    private void shut(float x, float y) { begun = false; sx = x; sy = y; }
    public void addRect(RectF r, Direction d) { on().addRect(rect(r), d.sk); shut(r.left, r.top); }
    public void addRect(float l, float t, float r, float q, Direction d) { addRect(new RectF(l, t, r, q), d); }
    public void addOval(RectF r, Direction d) { on().addOval(rect(r), d.sk); shut(r.right, r.centerY()); }
    public void addOval(float l, float t, float r, float q, Direction d) { addOval(new RectF(l, t, r, q), d); }
    public void addCircle(float x, float y, float r, Direction d) { on().addCircle(x, y, r, d.sk); shut(x + r, y); }
    public void addRoundRect(RectF r, float x, float y, Direction d) { Rect q = rect(r); x = Math.min(Math.abs(x), q.getWidth() / 2); y = Math.min(Math.abs(y), q.getHeight() / 2); on().addRRect(RRect.makeXYWH(q.getLeft(), q.getTop(), q.getWidth(), q.getHeight(), x, y), d.sk); shut(r.left, r.top + y); }
    public void addArc(RectF r, float from, float by) { on().addArc(rect(r), from, by); begun = true; }
    public void addPath(Path o) { on().addPath(o.sk()); begun = o.begun; sx = o.sx; sy = o.sy; }
    public void addPath(Path o, Matrix m) { on().addPath(o.sk(), m.sk()); float[] p = {o.sx, o.sy}; m.mapPoints(p); begun = o.begun; sx = p[0]; sy = p[1]; }
    public void offset(float x, float y) { on().offset(x, y); sx += x; sy += y; }
    public void transform(Matrix m) { transform(m, null); }
    public void transform(Matrix m, Path to) { Path o = to == null ? this : to; var p = sk().makeTransform(m.sk()); float[] q = {sx, sy}; m.mapPoints(q); boolean open = begun; o.b = new PathBuilder(p); o.made = p; o.begun = open; o.sx = q[0]; o.sy = q[1]; }
    public void computeBounds(RectF r, boolean exact) { if (b.isEmpty()) { r.setEmpty(); return; } Rect q = sk().computeTightBounds(); r.set(q.getLeft(), q.getTop(), q.getRight(), q.getBottom()); }
}

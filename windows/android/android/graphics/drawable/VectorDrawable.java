package android.graphics.drawable;

import android.graphics.*;
import io.github.humbleui.skija.Path;
import java.util.*;
import java.util.regex.*;
/** Android's drawings in XML: paths with plain colors or gradients. */
public class VectorDrawable extends Drawable {
    private static final class Shape { Path path; int fill, edge; float width; Paint.Cap cap = Paint.Cap.BUTT; Paint.Join join = Paint.Join.MITER; Shader shade; boolean odd; }
    private final List<Shape> shapes; private final float vw, vh; private final int w, h; private Integer tint; private int alpha = 255; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private VectorDrawable(List<Shape> s, float vw, float vh, int w, int h) { shapes = s; this.vw = vw; this.vh = vh; this.w = w; this.h = h; }
    @Override public Drawable mutate() { VectorDrawable d = new VectorDrawable(shapes, vw, vh, w, h); d.tint = tint; d.setBounds(getBounds()); return d; }
    @Override public void setTint(int c) { tint = c; invalidateSelf(); } @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); } @Override public void setColorFilter(ColorFilter f) {} @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return w; } @Override public int getIntrinsicHeight() { return h; }
    private int color(int c) { int a = c >>> 24; if (tint != null) { a = a * (tint >>> 24) / 255; c = tint; } return c & 0xFFFFFF | (a * alpha / 255) << 24; }
    @Override public void draw(Canvas c) {
        Rect b = getBounds(); if (b.isEmpty()) return; c.save(); c.translate(b.left, b.top); c.scale(b.width() / vw, b.height() / vh);
        for (Shape s : shapes) {
            if (s.fill != 0 || s.shade != null) { p.setStyle(Paint.Style.FILL); p.setShader(tint == null ? s.shade : null); p.setColor(s.shade != null && tint == null ? alpha << 24 : color(s.shade != null ? 0xFF000000 : s.fill)); draw(c, s); p.setShader(null); }
            if (s.edge != 0 && s.width > 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s.width); p.setStrokeCap(s.cap); p.setStrokeJoin(s.join); p.setColor(color(s.edge)); draw(c, s); }
        } c.restore();
    }
    private void draw(Canvas c, Shape s) { c.drawPath(s.path, p); }

    private static final Pattern TAG = Pattern.compile("<(/?)([\\w:]+)((?:[^>\"]|\"[^\"]*\")*?)(/?)>"), ATTR = Pattern.compile("([\\w:]+)\\s*=\\s*\"([^\"]*)\"");
    public static VectorDrawable read(String xml, float density) {
        List<Shape> all = new ArrayList<>(); float vw = 24, vh = 24; int w = 24, h = 24; Shape s = null; Map<String, String> g = null; List<Integer> cs = new ArrayList<>(); List<Float> at = new ArrayList<>(); Matcher m = TAG.matcher(xml.replaceAll("(?s)<!--.*?-->", ""));
        while (m.find()) {
            String n = m.group(2); boolean end = !m.group(1).isEmpty(); Map<String, String> a = new HashMap<>(); Matcher q = ATTR.matcher(m.group(3)); while (q.find()) a.put(q.group(1).replaceFirst("^\\w+:", ""), q.group(2));
            if (n.equals("vector") && !end) { vw = f(a, "viewportWidth", 24); vh = f(a, "viewportHeight", 24); w = Math.round(f(a, "width", 24) * density); h = Math.round(f(a, "height", 24) * density); }
            else if (n.equals("path") && !end) {
                s = new Shape(); s.path = Path.makeFromSVGString(a.get("pathData")); if (a.containsKey("fillColor")) s.fill = Color.parseColor(a.get("fillColor")); if (a.containsKey("strokeColor")) s.edge = Color.parseColor(a.get("strokeColor")); s.width = f(a, "strokeWidth", 0);
                String c = a.getOrDefault("strokeLineCap", "butt"), j = a.getOrDefault("strokeLineJoin", "miter"); s.cap = Paint.Cap.valueOf(c.toUpperCase()); s.join = Paint.Join.valueOf(j.toUpperCase()); all.add(s);
            } else if (n.equals("gradient") && !end) { g = a; cs.clear(); at.clear(); }
            else if (n.equals("item") && !end) { cs.add(Color.parseColor(a.get("color"))); at.add(f(a, "offset", 0)); }
            else if (n.equals("gradient") && s != null && g != null) {
                int[] c = cs.stream().mapToInt(x -> x).toArray(); float[] o = new float[c.length]; for (int i = 0; i < o.length; i++) o[i] = at.get(i);
                s.shade = "radial".equals(g.get("type")) ? new RadialGradient(f(g, "centerX", 0), f(g, "centerY", 0), f(g, "gradientRadius", 1), c, o, Shader.TileMode.CLAMP) : new LinearGradient(f(g, "startX", 0), f(g, "startY", 0), f(g, "endX", 0), f(g, "endY", 0), c, o, Shader.TileMode.CLAMP);
            }
        }
        return new VectorDrawable(all, vw, vh, w, h);
    }
    private static float f(Map<String, String> a, String k, float d) { String v = a.get(k); return v == null ? d : Float.parseFloat(v.replaceAll("[a-z]+$", "")); }
}

package android.graphics;

import io.github.humbleui.skija.*;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1, FILTER_BITMAP_FLAG = 2, DITHER_FLAG = 4, FAKE_BOLD_TEXT_FLAG = 32, SUBPIXEL_TEXT_FLAG = 128;
    public enum Style { FILL(PaintMode.FILL), STROKE(PaintMode.STROKE), FILL_AND_STROKE(PaintMode.STROKE_AND_FILL); final PaintMode sk; Style(PaintMode m) { sk = m; } }
    public enum Cap { BUTT(PaintStrokeCap.BUTT), ROUND(PaintStrokeCap.ROUND), SQUARE(PaintStrokeCap.SQUARE); final PaintStrokeCap sk; Cap(PaintStrokeCap c) { sk = c; } }
    public enum Join { MITER(PaintStrokeJoin.MITER), ROUND(PaintStrokeJoin.ROUND), BEVEL(PaintStrokeJoin.BEVEL); final PaintStrokeJoin sk; Join(PaintStrokeJoin j) { sk = j; } }
    public enum Align { LEFT, CENTER, RIGHT }
    public static class FontMetrics { public float top, ascent, descent, bottom, leading; }

    private final io.github.humbleui.skija.Paint sk; private Style style = Style.FILL; private Cap cap = Cap.BUTT; private Join join = Join.MITER; private Align align = Align.LEFT; private boolean smooth = true, dither, bold; private int color = 0xFF000000;
    private Shader shader; private io.github.humbleui.skija.Shader set; private ColorFilter filter; private MaskFilter mask; private PathEffect effect; private Xfermode xfer; private BlendMode blend = BlendMode.SRC_OVER; private float width;
    private Typeface face; private float size = 12, wide = 1, skew; private android.graphics.Text.Look look;

    public Paint() { sk = new io.github.humbleui.skija.Paint(); sk.setAntiAlias(false); }
    public Paint(int flags) { this(); sk.setAntiAlias((flags & 1) != 0); dither = (flags & 4) != 0; bold = (flags & 32) != 0; sk.setDither(dither); }
    public Paint(Paint o) { this(); set(o); }
    public void set(Paint o) {
        setAntiAlias(o.isAntiAlias()); setDither(o.dither); setStyle(o.style); setStrokeCap(o.cap); setStrokeJoin(o.join); align = o.align; smooth = o.smooth; bold = o.bold; setColor(o.color); shader = o.shader; setColorFilter(o.filter); setMaskFilter(o.mask); setPathEffect(o.effect); xfer = o.xfer; setBlendMode(o.blend); setStrokeWidth(o.width); face = o.face; size = o.size; wide = o.wide; skew = o.skew; look = null; sk.setStrokeMiter(o.sk.getStrokeMiter());
    }
    public void reset() { set(new Paint()); }
    /** For drawing right now. */
    io.github.humbleui.skija.Paint sk() { io.github.humbleui.skija.Shader s = shader == null ? null : shader.sk(smooth); if (s != set) { sk.setShader(s); set = s; } return sk; }

    public boolean isAntiAlias() { return sk.isAntiAlias(); }
    public void setAntiAlias(boolean on) { sk.setAntiAlias(on); }
    public boolean isDither() { return dither; }
    public void setDither(boolean on) { dither = on; sk.setDither(on); }
    public boolean isFilterBitmap() { return smooth; }
    public void setFilterBitmap(boolean on) { smooth = on; }
    public Style getStyle() { return style; }
    public void setStyle(Style s) { style = s; sk.setMode(s.sk); }
    public int getColor() { return color; }
    public void setColor(int c) { color = c; sk.setColor(c); }
    public int getAlpha() { return color >>> 24; }
    public void setAlpha(int a) { setColor(color & 0xFFFFFF | (a & 255) << 24); }
    public void setARGB(int a, int r, int g, int b) { setColor(Color.argb(a, r, g, b)); }
    public float getStrokeWidth() { return width; }
    public void setStrokeWidth(float w) { width = w; sk.setStrokeWidth(Math.max(0, w)); }
    public float getStrokeMiter() { return sk.getStrokeMiter(); }
    public void setStrokeMiter(float m) { sk.setStrokeMiter(m); }
    public Cap getStrokeCap() { return cap; }
    public void setStrokeCap(Cap c) { cap = c; sk.setStrokeCap(c.sk); }
    public Join getStrokeJoin() { return join; }
    public void setStrokeJoin(Join j) { join = j; sk.setStrokeJoin(j.sk); }
    public Shader getShader() { return shader; }
    public Shader setShader(Shader s) { shader = s; return s; }
    public ColorFilter getColorFilter() { return filter; }
    public ColorFilter setColorFilter(ColorFilter f) { filter = f; sk.setColorFilter(f == null ? null : f.sk); return f; }
    public MaskFilter getMaskFilter() { return mask; }
    public MaskFilter setMaskFilter(MaskFilter m) { mask = m; sk.setMaskFilter(m == null ? null : m.sk); return m; }
    public PathEffect getPathEffect() { return effect; }
    public PathEffect setPathEffect(PathEffect e) { effect = e; sk.setPathEffect(e == null ? null : e.sk); return e; }
    public Xfermode getXfermode() { return xfer; }
    public Xfermode setXfermode(Xfermode x) { xfer = x; setBlendMode(x == null ? null : x.blend); return x; }
    public BlendMode getBlendMode() { return blend == BlendMode.SRC_OVER ? null : blend; }
    public void setBlendMode(BlendMode b) { blend = b == null ? BlendMode.SRC_OVER : b; sk.setBlendMode(blend.sk); }

    public Align getTextAlign() { return align; }
    public void setTextAlign(Align a) { align = a; }
    public Typeface getTypeface() { return face; }
    public Typeface setTypeface(Typeface f) { face = f; look = null; return f; }
    public float getTextSize() { return size; }
    public void setTextSize(float s) { size = s; look = null; }
    public float getTextScaleX() { return wide; }
    public void setTextScaleX(float s) { wide = s; look = null; }
    public float getTextSkewX() { return skew; }
    public void setTextSkewX(float s) { skew = s; look = null; }
    public boolean isFakeBoldText() { return bold; }
    public void setFakeBoldText(boolean on) { bold = on; look = null; }
    android.graphics.Text.Look look() { if (look == null) look = new android.graphics.Text.Look(face == null ? Typeface.DEFAULT : face, size, wide, skew, bold); return look; }
    public float measureText(String s) { return look().width(s); }
    public float measureText(String s, int a, int b) { return measureText(s.substring(a, b)); }
    public void getTextBounds(String s, int a, int b, Rect r) { var q = look().font().measureText(s.substring(a, b)); r.set((int) Math.floor(q.getLeft()), (int) Math.floor(q.getTop()), (int) Math.ceil(q.getRight()), (int) Math.ceil(q.getBottom())); }
    public float ascent() { return look().ascent(); }
    public float descent() { return look().descent(); }
    public FontMetrics getFontMetrics() { FontMetrics m = new FontMetrics(); var q = look().font().getMetrics(); m.top = q.getTop(); m.ascent = q.getAscent(); m.descent = q.getDescent(); m.bottom = q.getBottom(); m.leading = q.getLeading(); return m; }
}

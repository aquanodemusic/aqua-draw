package android.graphics;

import io.github.humbleui.skija.*;
public class BitmapShader extends Shader {
    private final android.graphics.Bitmap b; private final TileMode x, y; private int seen; private boolean smooth;
    public BitmapShader(android.graphics.Bitmap b, TileMode x, TileMode y) { this.b = b; this.x = x; this.y = y; }
    @Override protected boolean old(boolean s) { return seen != b.version() || smooth != s; }
    @Override protected io.github.humbleui.skija.Shader make(boolean s) { smooth = s; seen = b.version(); return b.image().makeShader(x.sk, y.sk, b.sampling(s), matrix()); }
}

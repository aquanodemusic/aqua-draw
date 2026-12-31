package android.graphics;

public class ComposeShader extends Shader {
    private final Shader a, b; private final BlendMode m; private int va, vb; private boolean smooth;
    public ComposeShader(Shader dst, Shader src, PorterDuff.Mode m) { a = dst; b = src; this.m = m.blend; }
    public ComposeShader(Shader dst, Shader src, BlendMode m) { a = dst; b = src; this.m = m; }
    @Override protected boolean old(boolean s) { return smooth != s || va != a.version || vb != b.version || a.old(s) || b.old(s); }
    @Override protected io.github.humbleui.skija.Shader make(boolean s) { smooth = s; va = a.version; vb = b.version; io.github.humbleui.skija.Shader q = io.github.humbleui.skija.Shader.makeBlend(m.sk, a.sk(s), b.sk(s)); return matrix() == null ? q : q.makeWithLocalMatrix(matrix()); }
}

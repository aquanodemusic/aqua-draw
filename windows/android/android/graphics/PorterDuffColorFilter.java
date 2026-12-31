package android.graphics;

public class PorterDuffColorFilter extends ColorFilter { public PorterDuffColorFilter(int c, PorterDuff.Mode m) { sk = io.github.humbleui.skija.ColorFilter.makeBlend(c, m.blend.sk); } }

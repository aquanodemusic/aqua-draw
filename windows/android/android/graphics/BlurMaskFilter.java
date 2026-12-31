package android.graphics;

import io.github.humbleui.skija.FilterBlurMode;
public class BlurMaskFilter extends MaskFilter {
    public enum Blur { NORMAL, SOLID, OUTER, INNER }
    public BlurMaskFilter(float r, Blur b) { sk = io.github.humbleui.skija.MaskFilter.makeBlur(FilterBlurMode.valueOf(b.name()), r > 0 ? .57735f * r + .5f : 0); }
}

package android.text.style;

import android.graphics.drawable.Drawable;
public class ImageSpan extends DynamicDrawableSpan { private final Drawable d; public ImageSpan(Drawable d, int a) { this.d = d; } public Drawable getDrawable() { return d; } }

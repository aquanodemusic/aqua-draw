package android.view;

import android.graphics.Outline;
public abstract class ViewOutlineProvider { public static final ViewOutlineProvider BACKGROUND = new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { if (v.getBackground() != null) v.getBackground().getOutline(o); else { o.setRect(0, 0, v.getWidth(), v.getHeight()); o.setAlpha(0); } } }; public abstract void getOutline(View v, Outline o); }

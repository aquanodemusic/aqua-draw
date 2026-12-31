package android.graphics;

public class DashPathEffect extends PathEffect { public DashPathEffect(float[] on, float phase) { sk = io.github.humbleui.skija.PathEffect.makeDash(on, phase); } }

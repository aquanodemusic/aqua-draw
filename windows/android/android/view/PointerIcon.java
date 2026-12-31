package android.view;

public final class PointerIcon { public static final int TYPE_NULL = 0, TYPE_ARROW = 1000, TYPE_DEFAULT = 1000, TYPE_HAND = 1002, TYPE_CROSSHAIR = 1007, TYPE_TEXT = 1008, TYPE_GRAB = 1020; public final int type; private PointerIcon(int t) { type = t; } public static PointerIcon getSystemIcon(android.content.Context c, int t) { return new PointerIcon(t); } }

package android.view;

import android.graphics.Rect;
public class Gravity {
    public static final int NO_GRAVITY = 0, TOP = 0x30, BOTTOM = 0x50, LEFT = 3, RIGHT = 5, CENTER_VERTICAL = 0x10, CENTER_HORIZONTAL = 1, CENTER = 0x11, FILL = 0x77, FILL_VERTICAL = 0x70, FILL_HORIZONTAL = 7, START = 0x00800003, END = 0x00800005, HORIZONTAL_GRAVITY_MASK = 7, VERTICAL_GRAVITY_MASK = 0x70, RELATIVE_LAYOUT_DIRECTION = 0x00800000;
    public static void apply(int g, int w, int h, Rect in, Rect o) {
        int x = g & 7, y = g & 0x70; if (x == 7) { o.left = in.left; o.right = in.right; } else { o.left = x == 5 ? in.right - w : x == 1 ? in.left + (in.width() - w) / 2 : in.left; o.right = o.left + w; }
        if (y == 0x70) { o.top = in.top; o.bottom = in.bottom; } else { o.top = y == 0x50 ? in.bottom - h : y == 0x10 ? in.top + (in.height() - h) / 2 : in.top; o.bottom = o.top + h; }
    }
}

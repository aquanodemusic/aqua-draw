package android.view;

public class KeyEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, META_SHIFT_ON = 1, META_ALT_ON = 2, META_CTRL_ON = 4096, KEYCODE_BACK = 4, KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22, KEYCODE_A = 29, KEYCODE_C = 31, KEYCODE_V = 50, KEYCODE_X = 52, KEYCODE_Y = 53, KEYCODE_Z = 54, KEYCODE_TAB = 61, KEYCODE_SPACE = 62, KEYCODE_ENTER = 66, KEYCODE_DEL = 67, KEYCODE_ESCAPE = 111, KEYCODE_FORWARD_DEL = 112, KEYCODE_MOVE_HOME = 122, KEYCODE_MOVE_END = 123;
    private final int action, code, meta; public KeyEvent(int action, int code) { this(action, code, 0); } public KeyEvent(int action, int code, int meta) { this.action = action; this.code = code; this.meta = meta; }
    public int getAction() { return action; } public int getKeyCode() { return code; } public int getMetaState() { return meta; } public boolean isCtrlPressed() { return (meta & META_CTRL_ON) != 0; } public boolean isShiftPressed() { return (meta & META_SHIFT_ON) != 0; } public boolean isAltPressed() { return (meta & META_ALT_ON) != 0; }
}

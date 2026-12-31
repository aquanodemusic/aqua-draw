package android.view;

/** Nothing to hide and nothing to color: the frame around it belongs to Windows. */
public class Window { public WindowInsetsController getInsetsController() { return null; } public void setDecorFitsSystemWindows(boolean on) {} public View getDecorView() { return ViewRoot.now.getContent(); } }

package android.os;

public class Handler {
    private final Looper l; public Handler(Looper l) { this.l = l; } public Handler() { this(Looper.getMainLooper()); }
    public final boolean post(Runnable r) { l.add(this, r, SystemClock.uptimeMillis()); return true; }
    public final boolean postDelayed(Runnable r, long ms) { l.add(this, r, SystemClock.uptimeMillis() + Math.max(0, ms)); return true; }
    public final boolean postAtTime(Runnable r, long at) { l.add(this, r, at); return true; }
    public final void removeCallbacks(Runnable r) { l.remove(this, r); } public final void removeCallbacksAndMessages(Object o) { l.remove(this, null); } public final boolean hasCallbacks(Runnable r) { return l.has(this, r); }
}

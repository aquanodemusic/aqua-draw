package android.os;

import java.util.*;
/** What is to be done, and when. The window asks for it whenever Windows has nothing to say. */
public final class Looper {
    record Job(long at, long nr, Handler of, Runnable r) implements Comparable<Job> { @Override public int compareTo(Job o) { return at != o.at ? Long.compare(at, o.at) : Long.compare(nr, o.nr); } }
    private static final Looper MAIN = new Looper(); private final TreeSet<Job> jobs = new TreeSet<>(); private long count; private volatile Thread thread; private static Runnable wake = () -> {};
    public static Looper getMainLooper() { return MAIN; } public static Looper myLooper() { return Thread.currentThread() == MAIN.thread ? MAIN : null; } public Thread getThread() { return thread; }
    public static void prepareMain(Runnable wakes) { MAIN.thread = Thread.currentThread(); wake = wakes; }
    void add(Handler h, Runnable r, long at) { synchronized (jobs) { jobs.add(new Job(at, count++, h, r)); } if (Thread.currentThread() != thread) wake.run(); }
    void remove(Handler h, Runnable r) { synchronized (jobs) { jobs.removeIf(j -> j.of == h && (r == null || j.r == r)); } }
    boolean has(Handler h, Runnable r) { synchronized (jobs) { for (Job j : jobs) if (j.of == h && j.r == r) return true; return false; } }
    /** Does what is due, and says how many milliseconds there are until the next thing; -1: nothing is waiting. */
    public static long run() {
        long until = SystemClock.uptimeMillis() + 12; long last; synchronized (MAIN.jobs) { last = MAIN.count; }
        while (true) { Job j; synchronized (MAIN.jobs) { if (MAIN.jobs.isEmpty()) return -1; j = MAIN.jobs.first(); long t = SystemClock.uptimeMillis(); if (j.at > t) return j.at - t; if (t > until || j.nr >= last) return 0; MAIN.jobs.remove(j); } j.r.run(); }
    }
}

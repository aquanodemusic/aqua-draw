package android.view;

import java.util.*;
public final class Choreographer { private static List<Runnable> soon = new ArrayList<>(); public static void next(Runnable r) { soon.add(r); } public static boolean waits() { return !soon.isEmpty(); } public static void run() { List<Runnable> l = soon; soon = new ArrayList<>(); for (Runnable r : l) r.run(); } }

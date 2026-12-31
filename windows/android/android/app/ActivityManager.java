package android.app;

public class ActivityManager { public static class MemoryInfo { public long totalMem, availMem; } public void getMemoryInfo(MemoryInfo i) { i.totalMem = Math.min(Long.getLong("aqua.memory", 8L << 30), 16L << 30); i.availMem = i.totalMem / 2; } }

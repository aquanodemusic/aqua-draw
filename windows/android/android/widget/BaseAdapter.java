package android.widget;

import java.util.*;
public abstract class BaseAdapter implements ListAdapter { final List<Runnable> heard = new ArrayList<>(); public void notifyDataSetChanged() { for (Runnable r : new ArrayList<>(heard)) r.run(); } }

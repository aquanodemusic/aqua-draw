package android.widget;

import android.content.Context;
public abstract class AbsListView extends Rolling implements AdapterView<ListAdapter> { public static class LayoutParams extends FrameLayout.LayoutParams { public LayoutParams(int w, int h) { super(w, h); } } AbsListView(Context c) { super(c, true); } }

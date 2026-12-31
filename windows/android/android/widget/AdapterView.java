package android.widget;

import android.view.View;
public interface AdapterView<T> { interface OnItemClickListener { void onItemClick(AdapterView<?> p, View v, int i, long id); } interface OnItemLongClickListener { boolean onItemLongClick(AdapterView<?> p, View v, int i, long id); } }

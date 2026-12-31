package android.view;

public interface ViewParent { ViewParent getParent(); void requestDisallowInterceptTouchEvent(boolean on); void requestLayout(); void bringChildToFront(View v); }

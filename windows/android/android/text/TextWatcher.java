package android.text;

public interface TextWatcher { void beforeTextChanged(CharSequence s, int a, int n, int m); void onTextChanged(CharSequence s, int a, int n, int m); void afterTextChanged(Editable e); }

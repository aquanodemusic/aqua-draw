package android.content.res;

import java.io.*;
public final class AssetManager { public static final AssetManager ONE = new AssetManager(); public InputStream open(String n) throws IOException { InputStream i = AssetManager.class.getResourceAsStream("/assets/" + n); if (i == null) throw new FileNotFoundException(n); return i; } }

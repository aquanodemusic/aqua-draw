package android.os.storage;

import java.io.File;
public final class StorageVolume { private final File f; private final boolean first; StorageVolume(File f, boolean first) { this.f = f; this.first = first; } public File getDirectory() { return f; } public boolean isPrimary() { return first; } public String getDescription(android.content.Context c) { return f.getPath(); } }

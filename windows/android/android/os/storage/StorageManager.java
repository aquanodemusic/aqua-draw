package android.os.storage;

import java.io.File;
import java.util.*;
public class StorageManager { public List<StorageVolume> getStorageVolumes() { List<StorageVolume> l = new ArrayList<>(); l.add(new StorageVolume(new File(System.getProperty("user.home")), true)); for (File f : File.listRoots()) l.add(new StorageVolume(f, false)); return l; } }

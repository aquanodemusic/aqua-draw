package android.content;

import android.net.Uri;
import java.util.*;
public class ClipData { public static class Item { private final Uri u; Item(Uri u) { this.u = u; } public Uri getUri() { return u; } } private final List<Item> l = new ArrayList<>(); public ClipData(List<Uri> u) { for (Uri x : u) l.add(new Item(x)); } public int getItemCount() { return l.size(); } public Item getItemAt(int i) { return l.get(i); } }

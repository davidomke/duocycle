package com.davidomke.duocycle;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** SAF folder scan: root + one level of subfolders (pack may be nested one deep). */
public final class Scanner {
    private Scanner() {}

    private static final class Doc {
        String name;
        String uri;
        String folder; // subfolder name ("" at root) — priority names match it too
    }

    public static final class ScanResult {
        public List<Store.Entry> entries = new ArrayList<>();
        public int pairCount, singleCount, imageCount;
        public String summary = "";
    }

    public static ScanResult scan(Context ctx, Uri treeUri) {
        ScanResult res = new ScanResult();
        List<Doc> images = new ArrayList<>();
        try {
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            collect(ctx, treeUri, rootId, images, 0, "");
        } catch (Exception e) {
            Store.log(ctx, "scan failed for " + treeUri + ": " + e);
            res.summary = "Scan failed: " + e.getMessage();
            return res;
        }
        res.imageCount = images.size();

        // Map name -> uri (first wins), keep names list for the pure parser.
        Map<String, String> byName = new LinkedHashMap<>();
        Map<String, String> folderByName = new LinkedHashMap<>();
        List<String> names = new ArrayList<>();
        for (Doc d : images) {
            if (!byName.containsKey(d.name)) {
                byName.put(d.name, d.uri);
                folderByName.put(d.name, d.folder);
                names.add(d.name);
            } else {
                Store.log(ctx, "scan: duplicate filename ignored: " + d.name);
            }
        }
        PairParser.Result parsed = PairParser.parse(names);
        for (Map.Entry<String, String[]> e : parsed.pairs.entrySet()) {
            Store.Entry en = new Store.Entry();
            en.prefix = e.getKey();
            en.topUri = e.getValue()[0] != null ? byName.get(e.getValue()[0]) : null;
            en.bottomUri = e.getValue()[1] != null ? byName.get(e.getValue()[1]) : null;
            // Full filenames (incl. anything after -top/-bottom) + subfolder
            // names, so priority names match wherever the user put them.
            en.matchKey = FavoritesPolicy.matchKey(en.prefix,
                    e.getValue()[0], folderByName.get(e.getValue()[0]),
                    e.getValue()[1], folderByName.get(e.getValue()[1]));
            String pf = folderByName.get(e.getValue()[0]);
            en.folder = pf != null ? pf : folderByName.get(e.getValue()[1]);
            if (en.folder == null) en.folder = "";
            res.entries.add(en);
            res.pairCount++;
        }
        for (String s : parsed.singles) {
            Store.Entry en = new Store.Entry();
            en.prefix = stripExt(s);
            en.singleUri = byName.get(s);
            en.matchKey = FavoritesPolicy.matchKey(s, folderByName.get(s));
            en.folder = folderByName.get(s) == null ? "" : folderByName.get(s);
            res.entries.add(en);
            res.singleCount++;
        }
        Collections.sort(res.entries, new Comparator<Store.Entry>() {
            @Override public int compare(Store.Entry a, Store.Entry b) {
                return a.prefix.compareToIgnoreCase(b.prefix);
            }
        });
        res.summary = res.pairCount + " pairs, " + res.singleCount + " singles ("
                + res.imageCount + " images)";
        Store.log(ctx, "scan " + treeUri + " -> " + res.summary);
        for (Store.Entry e : res.entries) {
            Store.log(ctx, "  entry " + e.prefix
                    + (e.isPair() ? " pair top=" + (e.topUri != null) + " bottom=" + (e.bottomUri != null)
                                  : " single"));
        }
        return res;
    }

    private static void collect(Context ctx, Uri treeUri, String parentId,
                                List<Doc> images, int depth, String folderName) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
        String[] cols = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        Cursor cur = null;
        try {
            cur = ctx.getContentResolver().query(children, cols, null, null, null);
            if (cur == null) return;
            List<String[]> subdirs = new ArrayList<>();
            while (cur.moveToNext()) {
                String id = cur.getString(0);
                String name = cur.getString(1);
                String mime = cur.getString(2);
                if (name == null) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    subdirs.add(new String[]{id, name});
                } else if ((mime != null && mime.startsWith("image/")) || PairParser.isImage(name)) {
                    if (PairParser.isImage(name)) {
                        Doc d = new Doc();
                        d.name = name;
                        d.folder = folderName;
                        d.uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString();
                        images.add(d);
                    }
                }
            }
            if (depth == 0) {
                for (String[] sd : subdirs) {
                    Store.log(ctx, "scan: descending one level into subfolder " + sd[1]);
                    collect(ctx, treeUri, sd[0], images, depth + 1, sd[1]);
                }
            }
        } catch (Exception e) {
            Store.log(ctx, "scan collect error depth=" + depth + ": " + e);
        } finally {
            if (cur != null) cur.close();
        }
    }

    private static String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}

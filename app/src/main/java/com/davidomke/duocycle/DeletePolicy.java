package com.davidomke.duocycle;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure logic for locating / deleting the showing picture (v0.3.21):
 * which files an entry owns, whether they can be deleted through SAF,
 * the confirm wording, the parent document for the Files fallback,
 * and where the cycle lands after the current entry vanishes.
 */
public final class DeletePolicy {
    private DeletePolicy() {}

    /** Only SAF content documents can be opened in Files / deleted.
     *  Bundled samples (asset://) and nulls cannot. */
    public static boolean isDocumentUri(String uri) {
        return uri != null && uri.startsWith("content://");
    }

    /**
     * Files an entry owns, in delete order: a single's one file, or a
     * pair's top then bottom. Nulls, non-document URIs and duplicates
     * (half-pair reusing one file) are dropped.
     */
    public static List<String> filesFor(String singleUri, String topUri,
                                        String bottomUri) {
        List<String> out = new ArrayList<>();
        if (singleUri != null) {
            if (isDocumentUri(singleUri)) out.add(singleUri);
            return out;
        }
        if (isDocumentUri(topUri)) out.add(topUri);
        if (isDocumentUri(bottomUri) && !out.contains(bottomUri)) {
            out.add(bottomUri);
        }
        return out;
    }

    /** Confirm-dialog body. Pairs say plainly that both files go. */
    public static String confirmMessage(String displayName, int fileCount) {
        if (fileCount >= 2) {
            return "Delete \"" + displayName + "\"?\n\n"
                    + "This is a matched pair, so BOTH files (top and "
                    + "bottom) will be deleted from your wallpaper "
                    + "folder. This cannot be undone.";
        }
        return "Delete \"" + displayName + "\"?\n\n"
                + "The file will be deleted from your wallpaper "
                + "folder. This cannot be undone.";
    }

    /**
     * Parent document id for a SAF document id, e.g.
     * "primary:Pictures/walls/alex.jpg" -> "primary:Pictures/walls",
     * "primary:alex.jpg" -> "primary:" (the volume root). Null when
     * there is no parent to open.
     */
    public static String parentDocumentId(String documentId) {
        if (documentId == null) return null;
        int slash = documentId.lastIndexOf('/');
        if (slash >= 0) return documentId.substring(0, slash);
        int colon = documentId.indexOf(':');
        if (colon >= 0 && colon < documentId.length() - 1) {
            return documentId.substring(0, colon + 1);
        }
        return null;
    }

    /**
     * Cycle index after the current entry is deleted and the folder
     * rescanned: the following entry slides into the same slot, the
     * last entry wraps to the new last, empty folder -> -1.
     */
    public static int indexAfterDelete(int oldIndex, int newSize) {
        if (newSize <= 0) return -1;
        if (oldIndex < 0) return 0;
        return Math.min(oldIndex, newSize - 1);
    }
}

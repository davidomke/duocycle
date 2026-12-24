import com.davidomke.duocycle.DeletePolicy;

import java.util.List;

/** Pure-logic checks for locate/delete (v0.3.21). */
public class DeletePolicyTest {
    private static int checks = 0;

    private static void check(boolean cond, String what) {
        checks++;
        if (!cond) throw new AssertionError("FAILED: " + what);
    }

    public static void main(String[] args) {
        String top = "content://com.android.externalstorage.documents/tree/primary%3APictures/document/primary%3APictures%2Fa-top.jpg";
        String bottom = "content://com.android.externalstorage.documents/tree/primary%3APictures/document/primary%3APictures%2Fa-bottom.jpg";
        String single = "content://com.android.externalstorage.documents/tree/primary%3APictures/document/primary%3APictures%2Falex.jpg";

        // filesFor: single, pair, half-pair, samples, duplicates.
        List<String> f = DeletePolicy.filesFor(single, null, null);
        check(f.size() == 1 && f.get(0).equals(single), "single owns one file");
        f = DeletePolicy.filesFor(null, top, bottom);
        check(f.size() == 2 && f.get(0).equals(top) && f.get(1).equals(bottom),
                "pair owns top then bottom");
        f = DeletePolicy.filesFor(null, top, null);
        check(f.size() == 1, "half-pair owns one file");
        f = DeletePolicy.filesFor(null, top, top);
        check(f.size() == 1, "duplicate file listed once");
        f = DeletePolicy.filesFor("asset://samples/x.jpg", null, null);
        check(f.isEmpty(), "bundled sample not deletable");
        f = DeletePolicy.filesFor(null, "asset://samples/t.jpg", bottom);
        check(f.size() == 1 && f.get(0).equals(bottom),
                "non-document half dropped");
        check(DeletePolicy.filesFor(null, null, null).isEmpty(), "no files");
        check(!DeletePolicy.isDocumentUri(null), "null not a document");
        check(!DeletePolicy.isDocumentUri("asset://x"), "asset not a document");
        check(DeletePolicy.isDocumentUri(single), "content is a document");

        // Confirm wording: pair says BOTH, single does not.
        String pairMsg = DeletePolicy.confirmMessage("01-moonlit", 2);
        check(pairMsg.contains("BOTH files") && pairMsg.contains("01-moonlit"),
                "pair confirm names both files");
        String singleMsg = DeletePolicy.confirmMessage("alex", 1);
        check(!singleMsg.contains("BOTH") && singleMsg.contains("alex"),
                "single confirm plain");
        check(pairMsg.contains("cannot be undone")
                && singleMsg.contains("cannot be undone"), "undo warning");

        // Parent document ids.
        check("primary:Pictures/walls".equals(
                DeletePolicy.parentDocumentId("primary:Pictures/walls/alex.jpg")),
                "nested parent");
        check("primary:Pictures".equals(
                DeletePolicy.parentDocumentId("primary:Pictures/alex.jpg")),
                "one-deep parent");
        check("primary:".equals(
                DeletePolicy.parentDocumentId("primary:alex.jpg")),
                "root parent");
        check(DeletePolicy.parentDocumentId("primary:") == null, "root has no parent");
        check(DeletePolicy.parentDocumentId(null) == null, "null parent");
        check(DeletePolicy.parentDocumentId("noslash") == null, "bare id no parent");

        // Index after delete.
        check(DeletePolicy.indexAfterDelete(5, 100) == 5, "next slides into slot");
        check(DeletePolicy.indexAfterDelete(99, 99) == 98, "last wraps to new last");
        check(DeletePolicy.indexAfterDelete(0, 1) == 0, "one left");
        check(DeletePolicy.indexAfterDelete(0, 0) == -1, "empty folder");
        check(DeletePolicy.indexAfterDelete(-3, 10) == 0, "bad old index clamps");

        System.out.println("DeletePolicyTest OK (" + checks + " checks)");
    }
}

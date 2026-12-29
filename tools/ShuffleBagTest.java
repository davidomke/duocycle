import com.davidomke.duocycle.ShuffleBag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Desktop test for the shuffle-without-repeats bag. Run by build-apk.sh. */
public class ShuffleBagTest {
    private static int failures = 0;

    private static void check(String label, boolean actual, boolean expected) {
        if (actual != expected) {
            System.out.println("FAIL " + label + ": got " + actual + " expected " + expected);
            failures++;
        } else {
            System.out.println("ok   " + label + " -> " + actual);
        }
    }

    private static void checkInt(String label, int actual, int expected) {
        if (actual != expected) {
            System.out.println("FAIL " + label + ": got " + actual + " expected " + expected);
            failures++;
        } else {
            System.out.println("ok   " + label + " -> " + actual);
        }
    }

    private static List<String> keys(String... ks) {
        return new ArrayList<>(Arrays.asList(ks));
    }

    public static void main(String[] args) {
        Random r = new Random(42);

        // encode/decode roundtrip, blanks + dupes dropped.
        List<String> bag = keys("a", "b", "c");
        check("encode/decode roundtrip",
                ShuffleBag.decode(ShuffleBag.encode(bag)).equals(bag), true);
        check("decode drops dupes/blanks",
                ShuffleBag.decode("a\n\nb\na\n").equals(keys("a", "b")), true);
        check("decode null/empty",
                ShuffleBag.decode(null).isEmpty() && ShuffleBag.decode("").isEmpty(), true);

        // shuffled is a permutation; fresh bag excludes current.
        List<String> all = keys("a", "b", "c", "d", "e", "f", "g", "h");
        List<String> sh = ShuffleBag.shuffled(all, r);
        check("shuffled is a permutation",
                sh.size() == all.size() && new HashSet<>(sh).equals(new HashSet<>(all)), true);
        List<String> fresh = ShuffleBag.freshBag(all, "c", r);
        check("fresh bag excludes current, holds the rest",
                fresh.size() == all.size() - 1 && !fresh.contains("c"), true);

        // Full round: draw until refill; every key once, no repeats,
        // current never drawn first, refill excludes the last shown.
        String current = "a";
        List<String> b = ShuffleBag.freshBag(all, current, r);
        Set<String> shown = new HashSet<>();
        shown.add(current);
        boolean noRepeat = true;
        for (int i = 0; i < all.size() - 1; i++) {
            ShuffleBag.Draw d = ShuffleBag.draw(b, all, current, r);
            if (d.key == null || d.refilled || shown.contains(d.key)) noRepeat = false;
            shown.add(d.key);
            current = d.key;
            b = d.bag;
        }
        check("full round shows every picture exactly once", noRepeat
                && shown.equals(new HashSet<>(all)) && b.isEmpty(), true);
        ShuffleBag.Draw refill = ShuffleBag.draw(b, all, current, r);
        check("exhausted bag refills, never repeating the showing picture",
                refill.refilled && refill.key != null && !refill.key.equals(current)
                        && refill.bag.size() == all.size() - 2, true);

        // Current sitting in the bag (Previous / just enabled) is
        // skipped and dropped, not drawn.
        ShuffleBag.Draw skip = ShuffleBag.draw(keys("x", "y", "z"),
                keys("x", "y", "z"), "x", r);
        check("draw skips+drops current in bag",
                "y".equals(skip.key) && skip.bag.equals(keys("z")), true);

        // Stale keys in the bag (file deleted) never draw.
        ShuffleBag.Draw stale = ShuffleBag.draw(keys("gone", "y"),
                keys("x", "y"), "x", r);
        check("draw ignores stale keys", "y".equals(stale.key), true);

        // One-picture folder: nothing to draw.
        ShuffleBag.Draw single = ShuffleBag.draw(keys(), keys("only"), "only", r);
        check("single picture draws null", single.key == null, true);

        // Boost removal: a favorite shown by the boost leaves the bag
        // and cannot draw again this round.
        List<String> afterBoost = ShuffleBag.removeKey(keys("a", "b", "c"), "b");
        check("boost removal drops the key",
                afterBoost.equals(keys("a", "c")), true);
        boolean boostAbsent = true;
        List<String> bb = afterBoost;
        String cur = "z";
        for (int i = 0; i < 2; i++) {
            ShuffleBag.Draw d = ShuffleBag.draw(bb, keys("a", "b", "c", "z"), cur, r);
            if ("b".equals(d.key)) boostAbsent = false;
            cur = d.key;
            bb = d.bag;
        }
        check("boost-shown picture does not redraw this round", boostAbsent, true);

        // Rescan reconcile: missing drops, new joins remaining,
        // already-shown stays out, existing order preserved.
        List<String> known = keys("a", "b", "c", "d");       // last scan
        List<String> remaining = keys("c", "d");             // a,b shown; a=current
        List<String> rescanned = keys("b", "c", "d", "e", "f"); // a deleted, e+f new
        List<String> rec = ShuffleBag.reconcile(remaining, known, rescanned, "b", r);
        checkInt("reconcile size = remaining + new", rec.size(), 4);
        check("reconcile keeps remaining + adds new only",
                new HashSet<>(rec).equals(new HashSet<>(keys("c", "d", "e", "f"))), true);
        check("reconcile does not resurrect shown or add current",
                !rec.contains("b"), true);
        check("reconcile preserves existing relative order",
                rec.indexOf("c") < rec.indexOf("d"), true);

        // Reconcile with no known list = fresh bag minus current.
        List<String> first = ShuffleBag.reconcile(keys(), keys(), all, "a", r);
        check("first reconcile is a fresh bag",
                first.size() == all.size() - 1 && !first.contains("a"), true);

        // Rescan with nothing changed leaves the bag alone.
        List<String> same = ShuffleBag.reconcile(keys("c", "d"), known, known, "a", r);
        check("unchanged rescan keeps bag", same.equals(keys("c", "d")), true);

        if (failures > 0) {
            System.out.println("ShuffleBagTest: " + failures + " FAILURE(S)");
            System.exit(1);
        }
        System.out.println("ShuffleBagTest: all checks passed");
    }
}

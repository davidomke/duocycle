import com.davidomke.duocycle.FavoritesPolicy;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Desktop test for favorites-boost policy. Run by build-apk.sh. */
public class FavoritesPolicyTest {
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

    private static void checkList(String label, java.util.List<String> actual,
                                  java.util.List<String> expected) {
        if (!actual.equals(expected)) {
            System.out.println("FAIL " + label + ": got " + actual + " expected " + expected);
            failures++;
        } else {
            System.out.println("ok   " + label + " -> " + actual);
        }
    }

    public static void main(String[] args) {
        // Priority-names parsing: trim, dedupe, case, empty.
        checkList("parse basic",
                FavoritesPolicy.parseKeywords("Alex, Sam, family"),
                Arrays.asList("alex", "sam", "family"));
        checkList("parse trim+dedupe+case",
                FavoritesPolicy.parseKeywords("  Alex ,alex, SAM ,, Sam "),
                Arrays.asList("alex", "sam"));
        checkList("parse empty", FavoritesPolicy.parseKeywords(""),
                Arrays.<String>asList());
        checkList("parse null", FavoritesPolicy.parseKeywords(null),
                Arrays.<String>asList());
        checkList("parse only commas", FavoritesPolicy.parseKeywords(" , , "),
                Arrays.<String>asList());
        checkList("parse semicolons+quotes",
                FavoritesPolicy.parseKeywords("'Alex'; \"Sam\""),
                Arrays.asList("alex", "sam"));
        checkList("parse strips digits/punct",
                FavoritesPolicy.parseKeywords("alex2, sam!"),
                Arrays.asList("alex", "sam"));
        check("keywordsToText roundtrip",
                FavoritesPolicy.keywordsToText(
                        FavoritesPolicy.parseKeywords("Alex, Sam"))
                        .equals("alex, sam"), true);
        check("empty keywords match nothing",
                FavoritesPolicy.isAutoFavorite("28-alex-theater",
                        FavoritesPolicy.parseKeywords("")), false);
        check("user keyword matches",
                FavoritesPolicy.isAutoFavorite("alex-at-the-lake",
                        FavoritesPolicy.parseKeywords("Alex")), true);
        check("non-listed name no match",
                FavoritesPolicy.isAutoFavorite("alex-at-the-lake",
                        FavoritesPolicy.parseKeywords("Sam, family")), false);

        java.util.List<String> KW = FavoritesPolicy.parseKeywords(
                "Alex, Sam, family, Jo, Kim");
        // Auto-favorite token matching: whole tokens yes, buried no.
        check("alex token", FavoritesPolicy.isAutoFavorite("28-alex-theater", KW), true);
        check("alex+sam tokens", FavoritesPolicy.isAutoFavorite("alex-and-sam", KW), true);
        check("alex+sam pair name", FavoritesPolicy.isAutoFavorite("19-alex-and-sam", KW), true);
        check("sam token", FavoritesPolicy.isAutoFavorite("32-sam-green-handheld", KW), true);
        check("family token", FavoritesPolicy.isAutoFavorite("37-family-selfie", KW), true);
        check("case-insensitive", FavoritesPolicy.isAutoFavorite("ALEX_Solo", KW), true);
        check("underscore + digits", FavoritesPolicy.isAutoFavorite("IMG_alex_0042", KW), true);
        check("digit boundary", FavoritesPolicy.isAutoFavorite("alex2", KW), true);
        check("camelCase AlexSam", FavoritesPolicy.isAutoFavorite("AlexSam", KW), true);
        check("camelCase samAndAlex", FavoritesPolicy.isAutoFavorite("samAndAlex", KW), true);
        check("plural alexs", FavoritesPolicy.isAutoFavorite("alexs-trip", KW), true);
        check("meringue is not alex", FavoritesPolicy.isAutoFavorite("meringue-pie", KW), false);
        check("samson is not sam", FavoritesPolicy.isAutoFavorite("samson", KW), false);
        check("familyphoto buried", FavoritesPolicy.isAutoFavorite("familyphoto", KW), false);
        check("samantha is not sam", FavoritesPolicy.isAutoFavorite("samantha", KW), false);
        check("ordinary wallpaper", FavoritesPolicy.isAutoFavorite("01-moonlit-hills", KW), false);
        check("sample pair", FavoritesPolicy.isAutoFavorite("sample-moonlit-hills", KW), false);
        check("empty key", FavoritesPolicy.isAutoFavorite("", KW), false);
        check("null key", FavoritesPolicy.isAutoFavorite(null, KW), false);

        // Boost cadence clamp + counter.
        checkInt("clamp off", FavoritesPolicy.clampBoostEvery(0), 0);
        checkInt("clamp 2", FavoritesPolicy.clampBoostEvery(2), 2);
        checkInt("clamp 3", FavoritesPolicy.clampBoostEvery(3), 3);
        checkInt("clamp 4", FavoritesPolicy.clampBoostEvery(4), 4);
        checkInt("clamp 1 -> 3", FavoritesPolicy.clampBoostEvery(1), 3);
        checkInt("clamp 99 -> 3", FavoritesPolicy.clampBoostEvery(99), 3);
        checkInt("clamp -1 -> 3", FavoritesPolicy.clampBoostEvery(-1), 3);

        check("every3 advance1 normal", FavoritesPolicy.isBoostedAdvance(1, 3), false);
        check("every3 advance2 normal", FavoritesPolicy.isBoostedAdvance(2, 3), false);
        check("every3 advance3 boosted", FavoritesPolicy.isBoostedAdvance(3, 3), true);
        check("every3 advance4 normal", FavoritesPolicy.isBoostedAdvance(4, 3), false);
        check("every3 advance6 boosted", FavoritesPolicy.isBoostedAdvance(6, 3), true);
        check("every2 advance2 boosted", FavoritesPolicy.isBoostedAdvance(2, 2), true);
        check("every2 advance3 normal", FavoritesPolicy.isBoostedAdvance(3, 2), false);
        check("every4 advance8 boosted", FavoritesPolicy.isBoostedAdvance(8, 4), true);
        check("off never boosts", FavoritesPolicy.isBoostedAdvance(3, 0), false);
        check("off never boosts 100", FavoritesPolicy.isBoostedAdvance(100, 0), false);
        check("counter 0 never boosts", FavoritesPolicy.isBoostedAdvance(0, 3), false);
        check("corrupt cadence acts as 3", FavoritesPolicy.isBoostedAdvance(3, 7), true);

        // Boosted pool: starred union auto, auto toggle honored.
        java.util.List<String> keys = Arrays.asList(
                "01-moonlit", "28-alex-theater", "photo-a", "37-family-selfie", "photo-b");
        Set<String> starred = new HashSet<>(Arrays.asList("photo-a", "not-in-folder"));
        int[] pool = FavoritesPolicy.boostedPool(keys, null, starred, true, KW);
        checkInt("pool size starred+auto", pool.length, 3);
        checkInt("pool[0] auto alex", pool[0], 1);
        checkInt("pool[1] starred", pool[1], 2);
        checkInt("pool[2] auto family", pool[2], 3);
        int[] starredOnly = FavoritesPolicy.boostedPool(keys, null, starred, false, KW);
        checkInt("pool auto off = starred only", starredOnly.length, 1);
        checkInt("pool auto off index", starredOnly[0], 2);
        checkInt("pool empty when nothing marked",
                FavoritesPolicy.boostedPool(keys, null, new HashSet<String>(), false, KW).length, 0);
        checkInt("pool null keys",
                FavoritesPolicy.boostedPool(null, null, starred, true, KW).length, 0);

        // v0.3.10 matchKey: full filename + subfolder, not just pair prefix.
        // (Regression: "0 match" for names after -top/-bottom or only in
        // the subfolder name, e.g. a person folder of camera filenames.)
        check("matchKey joins parts",
                FavoritesPolicy.matchKey("beach", "beach-top-alex.jpg", "Family")
                        .equals("beach beach-top-alex.jpg Family"), true);
        check("matchKey skips null/empty",
                FavoritesPolicy.matchKey("alex-beach", null, "", "  ")
                        .equals("alex-beach"), true);
        check("name after -top matches via matchKey",
                FavoritesPolicy.isAutoFavorite(
                        FavoritesPolicy.matchKey("beach", "beach-top-alex.jpg", null), KW),
                true);
        check("name after -top missed by prefix alone (old bug)",
                FavoritesPolicy.isAutoFavorite("beach", KW), false);
        check("subfolder name matches camera filename",
                FavoritesPolicy.isAutoFavorite(
                        FavoritesPolicy.matchKey("IMG_1234.jpg", "Alex"), KW), true);
        check("family subfolder matches",
                FavoritesPolicy.isAutoFavorite(
                        FavoritesPolicy.matchKey("IMG_9876.jpg", "Family"), KW), true);
        check("camera filename alone matches nothing",
                FavoritesPolicy.isAutoFavorite(
                        FavoritesPolicy.matchKey("IMG_1234.jpg", ""), KW), false);
        check("single IMG_alex_01", FavoritesPolicy.isAutoFavorite(
                FavoritesPolicy.matchKey("IMG_alex_01.jpg", ""), KW), true);
        check("pair alex-sam full names", FavoritesPolicy.isAutoFavorite(
                FavoritesPolicy.matchKey("alex-sam", "alex-sam-top.jpg",
                        "alex-sam-bottom.jpg"), KW), true);
        check("uppercase subfolder", FavoritesPolicy.isAutoFavorite(
                FavoritesPolicy.matchKey("IMG_1.jpg", "ALEX"), KW), true);
        check("buried name in subfolder still no match",
                FavoritesPolicy.isAutoFavorite(
                        FavoritesPolicy.matchKey("IMG_1.jpg", "Alexandria"), KW), false);
        // Pool honors matchKeys while stars stay keyed by prefix.
        java.util.List<String> pfx = Arrays.asList("beach", "IMG_1234", "01-moonlit");
        java.util.List<String> mks = Arrays.asList(
                FavoritesPolicy.matchKey("beach", "beach-top-alex.jpg"),
                FavoritesPolicy.matchKey("IMG_1234.jpg", "Sam"),
                FavoritesPolicy.matchKey("01-moonlit-top.jpg", ""));
        int[] mkPool = FavoritesPolicy.boostedPool(pfx, mks,
                new HashSet<String>(), true, KW);
        checkInt("pool via matchKeys size", mkPool.length, 2);
        checkInt("pool via matchKeys [0]", mkPool[0], 0);
        checkInt("pool via matchKeys [1]", mkPool[1], 1);

        // Pick from pool: in-pool, no immediate repeat, empty fallback.
        int[] p = {5, 9, 12};
        checkInt("pick rand0", FavoritesPolicy.pickFromPool(p, 0, 0), 5);
        checkInt("pick rand1", FavoritesPolicy.pickFromPool(p, 0, 1), 9);
        checkInt("pick wraps rand", FavoritesPolicy.pickFromPool(p, 0, 4), 9);
        checkInt("pick avoids current", FavoritesPolicy.pickFromPool(p, 5, 0), 9);
        checkInt("pick avoids current wraps", FavoritesPolicy.pickFromPool(p, 12, 2), 5);
        checkInt("pick single pool may repeat",
                FavoritesPolicy.pickFromPool(new int[]{7}, 7, 0), 7);
        checkInt("pick empty pool fallback",
                FavoritesPolicy.pickFromPool(new int[0], 3, 0), -1);
        checkInt("pick null pool fallback",
                FavoritesPolicy.pickFromPool(null, 3, 0), -1);
        // Every rand lands inside the pool.
        boolean allInPool = true;
        for (int r = 0; r < 50; r++) {
            int pick = FavoritesPolicy.pickFromPool(p, 9, r);
            if (pick != 5 && pick != 12) allInPool = false; // never current 9
        }
        check("pick always in pool, never current", allInPool, true);

        // Star set toggle: add, remove, original untouched.
        Set<String> s0 = new HashSet<>(Arrays.asList("a"));
        Set<String> s1 = FavoritesPolicy.toggleStarred(s0, "b");
        check("star adds", s1.contains("b") && s1.contains("a"), true);
        check("star toggle leaves original", s0.contains("b"), false);
        Set<String> s2 = FavoritesPolicy.toggleStarred(s1, "b");
        check("star removes", s2.contains("b"), false);
        check("star toggle null set", FavoritesPolicy.toggleStarred(null, "x").contains("x"), true);
        checkInt("star toggle empty key no-op",
                FavoritesPolicy.toggleStarred(s0, "").size(), 1);

        // v0.3.18 exclude list + matched keyword + inPool.
        check("matchedKeyword alex",
                "alex".equals(FavoritesPolicy.matchedKeyword("28-alex-theater", KW)), true);
        check("matchedKeyword plural",
                "alex".equals(FavoritesPolicy.matchedKeyword("alexs-trip", KW)), true);
        check("matchedKeyword none",
                FavoritesPolicy.matchedKeyword("01-moonlit", KW) == null, true);
        check("matchedKeyword null key",
                FavoritesPolicy.matchedKeyword(null, KW) == null, true);
        check("inPool starred", FavoritesPolicy.inPool(true, false, false, false), true);
        check("inPool auto on", FavoritesPolicy.inPool(false, true, false, true), true);
        check("inPool auto off", FavoritesPolicy.inPool(false, true, false, false), false);
        check("inPool excluded auto out",
                FavoritesPolicy.inPool(false, true, true, true), false);
        check("inPool star beats exclude",
                FavoritesPolicy.inPool(true, true, true, true), true);
        check("inPool neither", FavoritesPolicy.inPool(false, false, true, true), false);
        Set<String> excl = new HashSet<>(Arrays.asList("28-alex-theater", "photo-a"));
        int[] exclPool = FavoritesPolicy.boostedPool(keys, null, starred, excl, true, KW);
        checkInt("pool excluded auto removed, starred kept", exclPool.length, 2);
        checkInt("pool excl [0] starred photo-a", exclPool[0], 2);
        checkInt("pool excl [1] family", exclPool[1], 3);
        checkInt("pool null excludes = old behaviour",
                FavoritesPolicy.boostedPool(keys, null, starred, null, true, KW).length, 3);

        if (failures > 0) {
            System.out.println(failures + " favorites-policy test failure(s)");
            System.exit(1);
        }
        System.out.println("favorites-policy tests passed");
    }
}

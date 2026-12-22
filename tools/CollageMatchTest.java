import com.davidomke.duocycle.CollageMatch;

import java.util.Arrays;
import java.util.List;

/** Desktop-JVM checks for collage partner matching (v0.3.16). */
public class CollageMatchTest {
    static int checks = 0;

    static void ok(boolean cond, String what) {
        checks++;
        if (!cond) throw new AssertionError("FAILED: " + what);
    }

    static List<String> list(String... s) { return Arrays.asList(s); }

    public static void main(String[] args) {
        // Tokenising: numbers/generic stripped, names kept, camel split.
        ok(CollageMatch.tokens("0014_Portal_wallpaper.jpg").contains("portal"),
                "portal token kept");
        ok(CollageMatch.tokens("0014_Portal_wallpaper.jpg").size() == 1,
                "number+generic+ext stripped");
        ok(CollageMatch.tokens("U2-live-photo").contains("u2"),
                "alphanumeric band name kept");
        ok(CollageMatch.tokens("SwitchfootLive").contains("switchfoot"),
                "camelCase split");
        ok(CollageMatch.tokens("alex-sam-top").contains("alex"),
                "name token kept");
        ok(!CollageMatch.tokens("alex-sam-top").contains("top"),
                "top stripped");
        ok(CollageMatch.numericPrefix("0014-portal") == 14, "numeric prefix");
        ok(CollageMatch.numericPrefix("portal") == -1, "no numeric prefix");

        // The reported case: Switchfoot live must pair with Switchfoot
        // album art, not the Relient K EP that happens to be next.
        List<String> names = list(
                "1200_switchfoot_live.jpg",
                "1201_relientk_ep_art.jpg",
                "1500_switchfoot_album.jpg",
                "1501_owlcity_live.jpg");
        List<String> prefixes = list("1200_switchfoot_live",
                "1201_relientk_ep_art", "1500_switchfoot_album",
                "1501_owlcity_live");
        List<String> folders = list("", "", "", "");
        List<CollageMatch.Ranked> r = CollageMatch.rank(names, prefixes, folders, 0);
        ok(!r.isEmpty() && r.get(0).index == 2,
                "switchfoot pairs switchfoot over relientk");
        ok(r.get(0).score >= CollageMatch.MATCH_MIN_SCORE,
                "switchfoot match clears threshold");
        ok(r.get(0).shared.contains("switchfoot"), "shared token reported");

        // Person names: alex-beach pairs another alex-* over nearer junk.
        names = list("alex-beach.jpg", "IMG_4521.jpg", "sam-beach.jpg",
                "alex-birthday.jpg");
        prefixes = list("alex-beach", "IMG_4521", "sam-beach", "alex-birthday");
        folders = list("", "", "", "");
        r = CollageMatch.rank(names, prefixes, folders, 0);
        ok(!r.isEmpty() && r.get(0).index == 3, "alex pairs alex");

        // Same subfolder pairs within itself even with camera filenames.
        names = list("IMG_0001.jpg Family", "IMG_0002.jpg Family",
                "IMG_0003.jpg");
        prefixes = list("IMG_0001", "IMG_0002", "IMG_0003");
        folders = list("Family", "Family", "");
        r = CollageMatch.rank(names, prefixes, folders, 0);
        ok(!r.isEmpty() && r.get(0).index == 1, "same subfolder pairs");
        ok(r.get(0).score >= CollageMatch.MATCH_MIN_SCORE,
                "subfolder match clears threshold");

        // No shared tokens / folder: nothing reaches match threshold,
        // caller falls back to the old forward scan.
        names = list("0014_portal.jpg", "0015_zelda.jpg", "0900_samus.jpg");
        prefixes = list("0014_portal", "0015_zelda", "0900_samus");
        folders = list("", "", "");
        r = CollageMatch.rank(names, prefixes, folders, 0);
        ok(r.isEmpty() || r.get(0).score < CollageMatch.MATCH_MIN_SCORE,
                "no-match stays below threshold (numeric bonus only)");

        // Determinism + tie-break: equal scores -> nearest forward,
        // and ranking twice gives the identical order.
        names = list("alex-beach.jpg", "alex-one.jpg", "alex-two.jpg",
                "alex-three.jpg");
        prefixes = list("alex-beach", "alex-one", "alex-two", "alex-three");
        folders = list("", "", "", "");
        List<CollageMatch.Ranked> r1 = CollageMatch.rank(names, prefixes, folders, 0);
        List<CollageMatch.Ranked> r2 = CollageMatch.rank(names, prefixes, folders, 0);
        ok(r1.size() == r2.size() && r1.get(0).index == r2.get(0).index,
                "deterministic ranking");
        ok(r1.get(0).index == 1, "tie breaks to nearest forward");

        // Rare token beats common token: "live" is everywhere, the
        // band name is not.
        names = list("switchfoot_live.jpg", "owlcity_live.jpg",
                "u2_live.jpg", "switchfoot_studio.jpg");
        prefixes = list("switchfoot_live", "owlcity_live", "u2_live",
                "switchfoot_studio");
        folders = list("", "", "", "");
        r = CollageMatch.rank(names, prefixes, folders, 0);
        ok(r.get(0).index == 3, "rare token outweighs common token");

        // Compound names (v0.3.17): powergirl pairs power_girl.
        names = list("powergirl_comic.jpg", "relientk_band.jpg",
                "power_girl_portrait.jpg");
        prefixes = list("powergirl_comic", "relientk_band",
                "power_girl_portrait");
        folders = list("", "", "");
        r = CollageMatch.rank(names, prefixes, folders, 0);
        ok(!r.isEmpty() && r.get(0).index == 2,
                "powergirl pairs power_girl");
        ok(r.get(0).score >= CollageMatch.MATCH_MIN_SCORE,
                "compound match clears threshold");

        // Buried substring must NOT match: lee buried inside sleep.
        names = list("lee_beach.jpg", "sleep_pie.jpg", "zelda.jpg");
        prefixes = list("lee_beach", "sleep_pie", "zelda");
        folders = list("", "", "");
        r = CollageMatch.rank(names, prefixes, folders, 0);
        ok(r.isEmpty() || r.get(0).score < CollageMatch.MATCH_MIN_SCORE,
                "lee does not match sleep");

        // A shared character token clears the threshold even when
        // common in the folder (the Rosalina case: score, not
        // threshold, was never the blocker).
        names = list("rosalina_galaxy.jpg", "rosalina_portrait.jpg",
                "relientk_band.jpg");
        prefixes = list("rosalina_galaxy", "rosalina_portrait",
                "relientk_band");
        folders = list("", "", "");
        r = CollageMatch.rank(names, prefixes, folders, 0);
        ok(!r.isEmpty() && r.get(0).index == 1
                        && r.get(0).score >= CollageMatch.MATCH_MIN_SCORE,
                "rosalina pairs rosalina");

        System.out.println("CollageMatchTest: " + checks + " checks OK");
    }
}

import com.davidomke.duocycle.UpdatePolicy;

/** Desktop test for update version comparison. Run by build-apk.sh. */
public class UpdatePolicyTest {
    private static int failures = 0;

    private static void check(String label, boolean actual, boolean expected) {
        if (actual != expected) {
            System.out.println("FAIL " + label + ": got " + actual + " expected " + expected);
            failures++;
        } else {
            System.out.println("ok   " + label + " -> " + actual);
        }
    }

    public static void main(String[] args) {
        String v = "0.3.6", stamp = "20261222-1300";
        check("newer patch", UpdatePolicy.isNewer("v0.3.7-20261225-0930", v, stamp), true);
        check("newer plain tag", UpdatePolicy.isNewer("v0.3.7", v, stamp), true);
        check("newer minor", UpdatePolicy.isNewer("v0.4.0", v, stamp), true);
        check("newer major", UpdatePolicy.isNewer("v1.0.0", v, stamp), true);
        check("same version later stamp",
                UpdatePolicy.isNewer("v0.3.6-20261222-1500", v, stamp), true);
        check("same version same stamp",
                UpdatePolicy.isNewer("v0.3.6-20261222-1300", v, stamp), false);
        check("same version earlier stamp",
                UpdatePolicy.isNewer("v0.3.6-20261222-0900", v, stamp), false);
        check("same version no stamp", UpdatePolicy.isNewer("v0.3.6", v, stamp), false);
        check("older patch", UpdatePolicy.isNewer("v0.3.5-20261225-0930", v, stamp), false);
        check("no v prefix", UpdatePolicy.isNewer("0.3.7", v, stamp), true);
        check("two-part version", UpdatePolicy.isNewer("v0.4", v, stamp), true);
        check("empty tag", UpdatePolicy.isNewer("", v, stamp), false);
        check("null tag", UpdatePolicy.isNewer(null, v, stamp), false);
        check("garbage tag", UpdatePolicy.isNewer("latest", v, stamp), false);
        check("beta suffix not newer",
                UpdatePolicy.isNewer("v0.3.6-beta", v, stamp), false);
        if (failures > 0) {
            System.out.println(failures + " update-policy test failure(s)");
            System.exit(1);
        }
        System.out.println("update-policy tests passed");
    }
}

import com.davidomke.duocycle.WidgetText;

/** Plain-main unit test for WidgetText.wrappable (run by build-apk.sh). */
public class WidgetTextTest {
    private static int checks = 0;

    private static void eq(String want, String got, String label) {
        checks++;
        if (!want.equals(got)) {
            throw new AssertionError(label + ": want [" + want.replace("\u200B", "|")
                    + "] got [" + got.replace("\u200B", "|") + "]");
        }
    }

    public static void main(String[] args) {
        eq("", WidgetText.wrappable(null), "null");
        eq("", WidgetText.wrappable(""), "empty");
        eq("Duo\u200BCycle", WidgetText.wrappable("DuoCycle"), "camelCase brand");
        // David's screenshot name: break after each underscore.
        eq("0014_\u200BPortal_\u200Bwallpaper",
                WidgetText.wrappable("0014_Portal_wallpaper"), "underscores");
        eq("alex-\u200Band-\u200Bsam",
                WidgetText.wrappable("alex-and-sam"), "hyphens");
        eq("Alex\u200BSam", WidgetText.wrappable("AlexSam"), "camelCase");
        eq("IMG2026", WidgetText.wrappable("IMG2026"), "no break in caps run");
        eq("a1\u200BB", WidgetText.wrappable("a1B"), "digit-to-upper");
        System.out.println("WidgetTextTest OK (" + checks + " checks)");
    }
}

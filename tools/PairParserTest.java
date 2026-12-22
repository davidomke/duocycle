import com.davidomke.duocycle.PairParser;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/** Reads filenames (one per line) on stdin, prints pair/single counts. Exits 1 on mismatch with args. */
public class PairParserTest {
    public static void main(String[] args) throws Exception {
        List<String> names = new ArrayList<>();
        BufferedReader br = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
        String line;
        while ((line = br.readLine()) != null) {
            line = line.trim();
            if (!line.isEmpty()) names.add(line);
        }
        PairParser.Result r = PairParser.parse(names);
        int complete = 0, half = 0;
        for (String[] slot : r.pairs.values()) {
            if (slot[0] != null && slot[1] != null) complete++; else half++;
        }
        System.out.println("pairs=" + r.pairs.size() + " complete=" + complete
                + " half=" + half + " singles=" + r.singles.size());
        for (java.util.Map.Entry<String, String[]> e : r.pairs.entrySet()) {
            System.out.println("  PAIR " + e.getKey() + " top=" + e.getValue()[0]
                    + " bottom=" + e.getValue()[1]);
        }
        for (String s : r.singles) System.out.println("  SINGLE " + s);
        if (args.length == 2) {
            int wantPairs = Integer.parseInt(args[0]);
            int wantSingles = Integer.parseInt(args[1]);
            if (r.pairs.size() != wantPairs || r.singles.size() != wantSingles) {
                System.out.println("FAIL expected pairs=" + wantPairs + " singles=" + wantSingles);
                System.exit(1);
            }
            System.out.println("PASS");
        }
    }
}

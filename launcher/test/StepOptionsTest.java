package xcpc;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import org.icpc.tools.contest.model.feed.NDJSONFeedParser;
import org.icpc.tools.contest.model.internal.Contest;
import org.icpc.tools.contest.model.internal.ResolveInfo;
import org.icpc.tools.contest.model.resolver.ResolverLogic;

/** Headless regression tests; no windows and no dependency on changing PTA sample counts. */
public class StepOptionsTest {
    private static int checks;
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }
    private static Properties props(String... entries) {
        Properties p = new Properties();
        for (int i = 0; i < entries.length; i += 2) p.setProperty(entries[i], entries[i + 1]);
        return p;
    }
    private static void checkRestore(Properties p, int mode, int n, String message) {
        check(StepOptions.restore(p).equals(new StepOptions(mode, n)), message);
    }
    private static void rejected(String value) {
        try { StepOptions.parseTop(value); throw new AssertionError("accepted invalid input: " + value); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    public static void main(String[] args) throws Exception {
        checkRestore(props(), StepOptions.ALL, 20, "fresh default");
        checkRestore(props("steps", "0"), StepOptions.ALL, 20, "legacy all");
        checkRestore(props("steps", "1"), StepOptions.TOP, 10, "legacy top 10");
        checkRestore(props("steps", "2"), StepOptions.TOP, 20, "legacy top 20");
        checkRestore(props("steps", "3"), StepOptions.ORIGINAL, 20, "legacy original");
        checkRestore(props("steps", "bad"), StepOptions.ALL, 20, "invalid legacy mode");
        checkRestore(props("steps", "-1"), StepOptions.ALL, 20, "negative legacy mode");
        checkRestore(props("steps", "1", "stepMode", "original", "stepTopRanks", "37"), StepOptions.ORIGINAL, 37, "new mode wins over legacy");
        checkRestore(props("steps", "3", "stepMode", "top", "stepTopRanks", "1"), StepOptions.TOP, 1, "top 1 persisted");
        checkRestore(props("stepMode", "top", "stepTopRanks", "10000"), StepOptions.TOP, 10000, "maximum persisted");
        for (String bad : List.of("0", "-1", "10001", "999999999999", "text"))
            checkRestore(props("stepMode", "top", "stepTopRanks", bad), StepOptions.TOP, 20, "invalid restored top " + bad);
        for (int mode : new int[]{StepOptions.ALL, StepOptions.TOP, StepOptions.ORIGINAL}) {
            for (int n : new int[]{1, 10, 20, 37, 10000}) {
                StepOptions options = new StepOptions(mode, n);
                Properties saved = props(); options.save(saved);
                check(options.equals(StepOptions.restore(saved)), "roundtrip " + mode + "/" + n);
                check(saved.getProperty("steps").equals(mode == StepOptions.ALL ? "0" : mode == StepOptions.ORIGINAL ? "3" : n == 10 ? "1" : "2"), "legacy compatibility field");
            }
        }
        check(StepOptions.parseTop("1") == 1, "parse minimum");
        check(StepOptions.parseTop("10000") == 10000, "parse maximum");
        check(StepOptions.parseTop("  37  ") == 37, "parse whitespace");
        check(StepOptions.parseTop("00020") == 20, "parse leading zero");
        for (String bad : new String[]{null, "", " ", "0", "10001", "-1", "+1", "1.5", "1e2", "1,000", "１２", "123456", "foo"}) rejected(bad);
        List<String> ranks = List.of("*", "1", "2", "*", "2", "4", "*", "5", "*");
        check(new StepOptions(StepOptions.TOP, 1).resolverRows(ranks) == 2, "leading star does not consume top 1");
        check(new StepOptions(StepOptions.TOP, 2).resolverRows(ranks) == 5, "tie group and intervening star included");
        check(new StepOptions(StepOptions.TOP, 3).resolverRows(ranks) == 5, "skipped competition rank has same cutoff");
        check(new StepOptions(StepOptions.TOP, 4).resolverRows(ranks) == 6, "next formal rank physical row");
        check(new StepOptions(StepOptions.TOP, 10000).resolverRows(ranks) == 8, "oversized top stops at last formal row");
        check(new StepOptions(StepOptions.TOP, 1).resolverRows(List.of("1", "2")) == 1, "top 1 exact row");
        check(new StepOptions(StepOptions.TOP, 1).resolverRows(List.of("1", "1", "3")) == 2, "champion tie included");
        check(new StepOptions(StepOptions.TOP, 20).resolverRows(List.of("*", "*")) == 0, "all star no formal rows");
        check(new StepOptions(StepOptions.TOP, 20).resolverRows(List.of()) == 0, "empty top rows");
        check(new StepOptions(StepOptions.ALL, 20).resolverRows(ranks) > ranks.size(), "all includes trailing stars");
        check(new StepOptions(StepOptions.ORIGINAL, 20).resolverRows(ranks) == -1, "original omits explicit threshold");

        if (args.length > 0) {
            Contest allStar = new Contest();
            try (InputStream input = Files.newInputStream(Path.of(args[0]))) { new NDJSONFeedParser().parse(allStar, input); }
            check(allStar.getNumTeams() > 0 && allStar.getAwards().length == 1, "all-star fixture");
            Field threshold = ResolverLogic.class.getDeclaredField("singleStepStartRow"); threshold.setAccessible(true);
            int defaultThreshold = threshold.getInt(new ResolverLogic(allStar, false));
            check(defaultThreshold == Math.min(12, allStar.getNumTeams()) - 1, "vendor no-medal default still uses first 12 physical rows");
            System.out.println("DIAGNOSTIC all-star without explicit singleStep uses zero-based threshold=" + defaultThreshold);
            ResolveInfo one = new ResolveInfo(); one.setSingleStepRow(0); allStar.add(one);
            check(threshold.getInt(new ResolverLogic(allStar, false)) == 0, "model accepts exact first row independently of CLI bug");
        }
        System.out.println("PASS " + checks + " headless step-option checks");
    }
}

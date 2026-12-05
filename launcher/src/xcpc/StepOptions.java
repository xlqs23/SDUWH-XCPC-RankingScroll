package xcpc;

import java.util.List;
import java.util.Properties;

/** Persistent step mode, including migration from the old fixed 10/20-row choices. */
record StepOptions(int mode, int topRanks) {
    static final int ALL = 0, TOP = 1, ORIGINAL = 2, MAX_TOP = 10000;

    StepOptions {
        if (mode < ALL || mode > ORIGINAL) throw new IllegalArgumentException("无效的推进方式。");
        if (topRanks < 1 || topRanks > MAX_TOP) throw new IllegalArgumentException("逐步揭晓名次请输入 1 到 10000 的整数。");
    }

    static StepOptions restore(Properties p) {
        int old = integer(p.getProperty("steps"), 0);
        int mode = switch (p.getProperty("stepMode", "")) {
            case "all" -> ALL;
            case "top" -> TOP;
            case "original" -> ORIGINAL;
            default -> old == 1 || old == 2 ? TOP : old == 3 ? ORIGINAL : ALL;
        };
        int top = integer(p.getProperty("stepTopRanks"), old == 1 ? 10 : 20);
        if (top < 1 || top > MAX_TOP) top = 20;
        return new StepOptions(mode, top);
    }

    void save(Properties p) {
        p.setProperty("stepMode", new String[]{"all", "top", "original"}[mode]);
        p.setProperty("stepTopRanks", Integer.toString(topRanks));
        // Keep older builds able to read the nearest original choice.
        p.setProperty("steps", Integer.toString(mode == ALL ? 0 : mode == ORIGINAL ? 3 : topRanks == 10 ? 1 : 2));
    }

    int resolverRows(List<String> orderedRanks) {
        if (mode == ORIGINAL) return -1;
        if (mode == ALL) return orderedRanks.size() + 1;
        int boundary = 0;
        for (int i = 0; i < orderedRanks.size(); i++) {
            String rank = orderedRanks.get(i);
            if (!rank.equals("*") && integer(rank, Integer.MAX_VALUE) <= topRanks) boundary = i + 1;
        }
        return boundary;
    }

    static int parseTop(String text) {
        if (text == null || !text.strip().matches("[0-9]{1,5}"))
            throw new IllegalArgumentException("逐步揭晓名次请输入 1 到 10000 的整数。");
        int n = Integer.parseInt(text.strip());
        if (n < 1 || n > MAX_TOP) throw new IllegalArgumentException("逐步揭晓名次请输入 1 到 10000 的整数。");
        return n;
    }

    private static int integer(String value, int fallback) {
        try { return Integer.parseInt(value); } catch (Exception e) { return fallback; }
    }
}

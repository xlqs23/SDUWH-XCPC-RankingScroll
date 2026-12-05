package xcpc;

/** Text-only compatibility for unofficial teams; original rendering is unchanged. */
public final class RankDisplay {
    private RankDisplay() {}

    public static String format(int rank) {
        return rank == 0 ? "*" : Integer.toString(rank);
    }

    public static String formatInfo(int rank) {
        return "# " + format(rank);
    }
}

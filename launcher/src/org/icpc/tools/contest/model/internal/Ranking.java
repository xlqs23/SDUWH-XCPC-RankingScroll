package org.icpc.tools.contest.model.internal;

import java.text.Collator;
import java.text.ParseException;
import java.text.RuleBasedCollator;
import java.util.Arrays;
import java.util.Locale;
import org.icpc.tools.contest.model.IContest;
import org.icpc.tools.contest.model.IStanding;
import org.icpc.tools.contest.model.ITeam;

/** Resolver 2.7.1470 compatibility overlay. Original sorting rules, official ranks skip starred teams. */
public class Ranking {
    public static final String STAR_GROUP = "xcpc-starred";
    private static final Collator COLLATOR;
    static {
        RuleBasedCollator base = (RuleBasedCollator) Collator.getInstance(Locale.US);
        Collator result = base;
        try { result = new RuleBasedCollator(base.getRules().replaceAll("<'_'", "<' '<'_'")); }
        catch (ParseException ignored) { }
        COLLATOR = result;
    }
    private Ranking() { }
    public static boolean isStarred(ITeam team) {
        return team.getGroupIds() != null && Arrays.asList(team.getGroupIds()).contains(STAR_GROUP);
    }
    protected static void rankIt(IContest contest, ITeam[] teams, IStanding[] standings, int[] order) {
        // Keep the original comparison and pairwise swap behavior, including exact tie ordering.
        boolean passFail = contest.getScoreboardType() == IContest.ScoreboardType.PASS_FAIL;
        for (int i = 0; i < order.length - 1; i++) {
            for (int j = i + 1; j < order.length; j++) {
                if (compare(standings[order[i]], standings[order[j]], teams[order[i]], teams[order[j]], passFail) > 0) {
                    int swap = order[i]; order[i] = order[j]; order[j] = swap;
                }
            }
        }
        int officialCount = 0;
        IStanding previous = null;
        for (int index : order) {
            Standing standing = (Standing) standings[index];
            if (isStarred(teams[index])) { standing.setRank(0); continue; }
            officialCount++;
            standing.setRank(previous != null && tied(previous, standing, passFail) ? previous.getRank() : officialCount);
            previous = standing;
        }
    }
    private static boolean tied(IStanding a, IStanding b, boolean passFail) {
        return (passFail ? a.getNumSolved() == b.getNumSolved() && a.getTime() == b.getTime()
                         : a.getScore() == b.getScore()) && a.getLastSolutionTime() == b.getLastSolutionTime();
    }
    private static int compare(IStanding a, IStanding b, ITeam ta, ITeam tb, boolean passFail) {
        int c;
        if (passFail) {
            c = Integer.compare(b.getNumSolved(), a.getNumSolved()); if (c != 0) return c;
            c = Long.compare(a.getTime(), b.getTime()); if (c != 0) return c;
            c = Long.compare(a.getLastSolutionTime(), b.getLastSolutionTime()); if (c != 0) return c;
        } else {
            c = Double.compare(b.getScore(), a.getScore()); if (c != 0) return c;
            if (b.getLastSolutionTime() >= 0 && a.getLastSolutionTime() < 0) return 1;
            if (a.getLastSolutionTime() >= 0 && b.getLastSolutionTime() < 0) return -1;
            c = Long.compare(a.getLastSolutionTime(), b.getLastSolutionTime()); if (c != 0) return c;
        }
        String aName = ta.getActualDisplayName(), bName = tb.getActualDisplayName();
        if (aName == null || bName == null) return 0;
        synchronized (COLLATOR) { return COLLATOR.compare(aName, bName); }
    }
}

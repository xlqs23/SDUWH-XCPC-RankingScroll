import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import xcpc.ContestService;
import org.icpc.tools.contest.model.*;
import org.icpc.tools.contest.model.feed.*;
import org.icpc.tools.contest.model.internal.*;
import org.icpc.tools.contest.model.resolver.*;

/** Portable headless tests against the synthetic public demo. All outputs go to a build staging directory. */
public final class PortableBackendTest {
    private static int checks;
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
    @FunctionalInterface private interface CheckedAction { void run() throws Exception; }
    private static void rejects(Class<? extends Exception> type, CheckedAction action, String message) throws Exception {
        try { action.run(); throw new AssertionError(message); }
        catch (Exception e) { if (!type.isInstance(e)) throw e; checks++; }
    }
    private static Contest readFeed(Path file) throws Exception {
        Contest contest = new Contest();
        try (InputStream in = Files.newInputStream(file)) { new NDJSONFeedParser().parse(contest, in); }
        return contest;
    }
    private static ContestService.ResultRow row(ContestService.Prepared data, String id) {
        return data.rows.stream().filter(r -> r.id.equals(id)).findFirst().orElseThrow();
    }
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Usage: PortableBackendTest <demo XML> <staged output directory>");
        Path original = Path.of(args[0]).toAbsolutePath().normalize();
        Path folder = Path.of(args[1]).toAbsolutePath().normalize(); Files.createDirectories(folder);
        byte[] before = Files.readAllBytes(original);
        ContestService.Loaded loaded = ContestService.load(original);
        check(loaded.teams.size() >= 4 && loaded.submissionCount > 0, "non-empty demo with enough award candidates");
        check(loaded.pendingCount == 0, "all demo submissions judged");
        int freeze = loaded.freezeMinutes;
        check(freeze > 0 && freeze <= loaded.durationMinutes, "valid freeze metadata");
        ContestService.Prepared normal = ContestService.prepare(loaded, Set.of(), 1, 2, 1, freeze, folder.resolve("normal.ndjson"));
        String winner = normal.rows.get(0).id;
        if (loaded.contestId.equals("demo-contest")) {
            check(loaded.teams.size() == 8 && loaded.submissionCount == 20, "public demo counts");
            check(loaded.durationMinutes == 120 && freeze == 30, "public demo duration and freeze");
            Map<String, long[]> expected = Map.of(
                "101", new long[]{3,160,1}, "102", new long[]{3,170,2},
                "103", new long[]{2,110,3}, "104", new long[]{2,110,3},
                "105", new long[]{2,155,5}, "106", new long[]{1,25,6},
                "107", new long[]{1,100,7}, "108", new long[]{0,0,8});
            for (var entry : expected.entrySet()) {
                var result = row(normal, entry.getKey()); long[] score = entry.getValue();
                check(result.solved == score[0] && result.penaltyMinutes == score[1] && result.rank.equals(Long.toString(score[2])), "independently specified score for " + entry.getKey());
            }
            check(normal.warnings.stream().anyMatch(w -> w.contains("并列")), "tied award boundary warned");
        }
        ContestService.Prepared starred = ContestService.prepare(loaded, Set.of(winner), 1, 1, 1, freeze, folder.resolve("starred.ndjson"));
        check(row(starred, winner).starred && row(starred, winner).rank.equals("*"), "winner starred");
        check(row(starred, winner).award.isEmpty(), "star receives no medal");
        check(starred.rows.get(1).rank.equals("1") && starred.rows.get(1).award.equals("金奖"), "next team promoted to formal gold");
        check(starred.rows.stream().filter(r -> !r.award.isEmpty()).count() == 3, "exact medal counts");
        check(starred.rows.stream().noneMatch(r -> r.starred && !r.award.isEmpty()), "all awards exclude stars");
        Contest contest = readFeed(starred.feed);
        check(contest.getNumTeams() == loaded.teams.size() && contest.getNumSubmissions() == loaded.submissionCount, "NDJSON roundtrip counts");
        check(contest.getStanding(contest.getTeamById(winner)).getRank() == 0, "star rank preserved in model");
        check(contest.getState().isDoneUpdating(), "generated contest final state");
        List<String> validation = contest.validate();
        check(validation == null || validation.isEmpty(), "valid generated feed: " + validation);
        ResolverLogic logic = new ResolverLogic(contest, false);
        List<ResolutionUtil.ResolutionStep> resolution = logic.resolveFrom(false);
        check(!resolution.isEmpty(), "official Resolver produces replay steps");
        Contest frozen = logic.getFrozenContest();
        int pending = 0;
        for (ISubmission submission : frozen.getSubmissions()) if (!frozen.isJudged(submission)) pending++;
        check(pending > 0, "freeze produces pending submissions");
        if (loaded.contestId.equals("demo-contest")) check(pending == 9, "nine demo freeze submissions");
        check(frozen.getStanding(frozen.getTeamById(winner)).getRank() == 0, "star survives frozen clone");
        Contest disk = DiskContestSource.loadContest(starred.feed.toFile(), null);
        check(disk.getNumTeams() == loaded.teams.size() && disk.getAwards().length == 3, "actual Resolver disk loader");
        ContestService.Prepared none = ContestService.prepare(loaded, Set.of(winner), 0, 0, 0, freeze, folder.resolve("none.ndjson"));
        Contest noAwards = readFeed(none.feed);
        check(noAwards.getAwards().length == 1 && noAwards.getAwards()[0].getTeamIds().length == 0, "no default medals when all counts are zero");
        new ResolverLogic(noAwards, false).resolveFrom(false);
        Set<String> allStars = new HashSet<>(); for (var team : loaded.teams) allStars.add(team.id);
        ContestService.Prepared all = ContestService.prepare(loaded, allStars, 0, 0, 0, loaded.durationMinutes, folder.resolve("all-star.ndjson"));
        check(all.rows.stream().allMatch(r -> r.starred && r.rank.equals("*") && r.award.isEmpty()), "all-star contest and full freeze");
        rejects(IllegalArgumentException.class, () -> ContestService.prepare(loaded, Set.of(), loaded.teams.size() + 1, 0, 0, freeze, folder.resolve("bad.ndjson")), "excess medals accepted");
        rejects(IllegalArgumentException.class, () -> ContestService.prepare(loaded, Set.of("not-a-team"), 0, 0, 0, freeze, folder.resolve("bad.ndjson")), "unknown star accepted");
        rejects(IllegalArgumentException.class, () -> ContestService.prepare(loaded, Set.of(), 0, 0, 0, 0, folder.resolve("bad.ndjson")), "zero freeze accepted");
        rejects(IOException.class, () -> ContestService.prepare(loaded, Set.of(), 0, 0, 0, freeze, original), "source overwrite accepted");
        String xml = new String(before, StandardCharsets.UTF_8);
        Path pendingFile = folder.resolve("pending.xml"); Files.writeString(pendingFile, xml.replaceFirst("<judged>True</judged>", "<judged>False</judged>"));
        ContestService.Loaded pendingData = ContestService.load(pendingFile);
        check(pendingData.pendingCount == 1, "unjudged submission detected");
        rejects(IllegalArgumentException.class, () -> ContestService.prepare(pendingData, Set.of(), 0, 0, 0, freeze, folder.resolve("pending.ndjson")), "unjudged contest accepted");
        Path unknown = folder.resolve("unknown.xml"); Files.writeString(unknown, xml.replaceFirst("<result>[^<]+</result>", "<result>UNKNOWN_RESULT</result>"));
        rejects(IOException.class, () -> ContestService.load(unknown), "unknown judgement accepted");
        Path unsafe = folder.resolve("unsafe.xml"); Files.writeString(unsafe, "<?xml version=\"1.0\"?><!DOCTYPE contest [<!ENTITY unexpected \"invalid\">]><contest>&unexpected;</contest>");
        rejects(org.xml.sax.SAXParseException.class, () -> ContestService.load(unsafe), "DOCTYPE accepted");
        Path noAc = folder.resolve("no-ac.xml"); Files.writeString(noAc, xml.replace("<result>AC</result>", "<result>WA</result>").replace("<solved>true</solved>", "<solved>false</solved>"));
        ContestService.Loaded noAcData = ContestService.load(noAc);
        check(noAcData.teams.stream().allMatch(r -> r.solved == 0), "zero-solve contest");
        ContestService.Prepared noAcResult = ContestService.prepare(noAcData, Set.of(winner), 1, 0, 0, freeze, folder.resolve("no-ac.ndjson"));
        check(noAcResult.rows.stream().filter(r -> !r.starred).allMatch(r -> r.rank.equals("1")), "zero-solve formal ties skip star");
        check(noAcResult.warnings.stream().anyMatch(w -> w.contains("未通过题目")), "zero-solve medal warning");
        check(loaded.teams.stream().noneMatch(r -> r.starred), "source model immutable across preparations");
        check(Arrays.equals(before, Files.readAllBytes(original)), "source XML unchanged");
        System.out.println("PASS " + checks + " portable backend checks; resolver steps=" + resolution.size() + "; frozen pending=" + pending);
    }
}

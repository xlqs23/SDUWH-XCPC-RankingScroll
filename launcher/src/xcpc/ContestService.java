package xcpc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;
import org.icpc.tools.contest.model.*;
import org.icpc.tools.contest.model.feed.*;
import org.icpc.tools.contest.model.internal.*;

/** Read-only PTA import, official score calculation, and isolated generated Resolver feed. */
public final class ContestService {
    public static final String STAR_GROUP = "xcpc-starred";
    private ContestService() { }

    public static final class TeamRow {
        public final String id, name, organization;
        public final boolean starred;
        public final int solved;
        public final long penaltyMinutes;
        private TeamRow(Contest contest, ITeam team) {
            id = team.getId(); name = team.getActualDisplayName(); organization = organization(contest, team);
            starred = Ranking.isStarred(team); IStanding s = contest.getStanding(team);
            solved = s.getNumSolved(); penaltyMinutes = s.getTime() / 60000;
        }
    }
    public static final class Loaded {
        public final Path source;
        public final String title, contestId;
        public final int durationMinutes, freezeMinutes, submissionCount, pendingCount, problemCount;
        public final List<TeamRow> teams;
        public final List<String> warnings;
        private final Contest contest;
        private Loaded(Path source, Contest contest, List<String> warnings) {
            this.source = source; this.contest = contest; this.title = contest.getActualFormalName();
            contestId = contest.getId() == null ? title : contest.getId();
            durationMinutes = (int)(contest.getDuration() / 60000);
            freezeMinutes = contest.getFreezeDuration() == null ? 60 : (int)(contest.getFreezeDuration() / 60000);
            submissionCount = contest.getNumSubmissions();
            problemCount = contest.getNumProblems();
            int pending = 0;
            for (ISubmission sub : contest.getSubmissions()) if (!contest.isJudged(sub)) pending++;
            pendingCount = pending;
            ArrayList<TeamRow> rows = new ArrayList<>();
            for (ITeam team : contest.getTeams()) rows.add(new TeamRow(contest, team));
            teams = Collections.unmodifiableList(rows); this.warnings = Collections.unmodifiableList(warnings);
        }
    }
    public static final class ResultRow {
        public final String id, name, organization, rank, award;
        public final boolean starred;
        public final int solved;
        public final long penaltyMinutes;
        private ResultRow(Contest contest, ITeam team, String award) {
            id = team.getId(); name = team.getActualDisplayName(); organization = organization(contest, team);
            starred = Ranking.isStarred(team); IStanding s = contest.getStanding(team);
            rank = starred ? "*" : String.valueOf(s.getRank()); this.award = award;
            solved = s.getNumSolved(); penaltyMinutes = s.getTime() / 60000;
        }
    }
    public static final class Prepared {
        public final Path feed;
        public final List<ResultRow> rows;
        public final List<String> warnings;
        public final int goldCount, silverCount, bronzeCount;
        private Prepared(Path feed, List<ResultRow> rows, List<String> warnings, int gold, int silver, int bronze) {
            this.feed = feed; this.rows = Collections.unmodifiableList(rows);
            this.warnings = Collections.unmodifiableList(warnings);
            goldCount = gold; silverCount = silver; bronzeCount = bronze;
        }
    }

    public static Loaded load(Path source) throws Exception {
        source = source.toAbsolutePath().normalize();
        if (!Files.isRegularFile(source)) throw new IOException("找不到比赛 XML 文件：" + source);
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false); factory.setExpandEntityReferences(false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Document doc;
        try (InputStream input = Files.newInputStream(source)) { doc = factory.newDocumentBuilder().parse(input); }
        Element root = doc.getDocumentElement();
        if (!"contest".equals(root.getTagName())) throw new IOException("请选择 PTA 导出的比赛 XML（根元素应为 contest）。");
        requireUnique(root, "team"); requireUnique(root, "problem"); requireUnique(root, "run");
        List<String> warnings = new ArrayList<>();
        Map<String, String> languageNames = new HashMap<>();
        for (Element language : children(root, "language")) languageNames.put(value(language, "id"), value(language, "name"));
        Set<String> judgementNames = new HashSet<>();
        for (Element judgement : children(root, "judgement")) judgementNames.add(value(judgement, "acronym"));
        List<Element> runs = children(root, "run");
        if (runs.isEmpty()) warnings.add("文件中没有提交记录。");
        // PTA supplies language IDs; the legacy ICPC importer expects language names.
        for (Element run : runs) {
            if ("true".equalsIgnoreCase(value(run, "judged")) && !judgementNames.isEmpty() && !judgementNames.contains(value(run, "result")))
                throw new IOException("提交 " + value(run, "id") + " 使用了未知的判题结果：" + value(run, "result"));
            Element language = child(run, "language");
            if (language != null && languageNames.containsKey(language.getTextContent().trim()))
                language.setTextContent(languageNames.get(language.getTextContent().trim()));
        }
        // PTA exports newest-first. Feed event history must be chronological for freeze/replay.
        for (Element run : runs) {
            try { number(value(run, "time")); }
            catch (IllegalArgumentException e) { throw new IOException("提交 " + value(run, "id") + " 的比赛时间无效。", e); }
        }
        runs.sort(Comparator.comparingDouble(run -> number(value(run, "time"))));
        for (Element run : runs) root.removeChild(run);
        Element finalized = child(root, "finalized");
        for (Element run : runs) root.insertBefore(run, finalized);
        ByteArrayOutputStream xml = new ByteArrayOutputStream();
        TransformerFactory tf = TransformerFactory.newInstance();
        tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, ""); tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        Transformer transformer = tf.newTransformer(); transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        transformer.transform(new DOMSource(doc), new StreamResult(xml));
        Contest contest;
        try (InputStream normalized = new ByteArrayInputStream(xml.toByteArray())) {
            contest = XMLFeedParser.importFromStream(normalized, null);
        }
        if (contest.getInfo() == null || contest.getDuration() <= 0 || contest.getStartTime() == null)
            throw new IOException("比赛信息缺少有效的开始时间或时长。");
        if (contest.getNumTeams() == 0 || contest.getNumProblems() == 0)
            throw new IOException("XML 中没有有效的队伍或题目。");
        if (contest.getScoreboardType() != IContest.ScoreboardType.PASS_FAIL)
            throw new IOException("此助手用于 ICPC/ACM 赛制，不支持按分数计分的比赛。");
        // Legacy region is not mapped to current group_ids by this Resolver release.
        for (Element rawTeam : children(root, "team")) {
            ITeam old = contest.getTeamById(value(rawTeam, "id"));
            if (old == null) continue;
            Team team = (Team)((ContestObject)old).clone();
            String region = value(rawTeam, "region");
            for (IGroup group : contest.getGroups()) {
                if (region.equals(group.getId()) || region.equals(group.getName())) {
                    team.add("group_ids", new String[]{group.getId()}); break;
                }
            }
            contest.add(team);
        }
        // Testcase counts are not exported by PTA and do not affect scoring.
        for (IProblem old : contest.getProblems()) {
            if (old.getTestDataCount() <= 0) {
                Problem problem = (Problem)((ContestObject)old).clone(); problem.add("test_data_count", "1"); contest.add(problem);
            }
        }
        for (ISubmission submission : contest.getSubmissions()) {
            if (contest.getTeamById(submission.getTeamId()) == null)
                throw new IOException("提交 " + submission.getId() + " 引用了不存在的队伍。");
            if (contest.getProblemById(submission.getProblemId()) == null)
                throw new IOException("提交 " + submission.getId() + " 引用了不存在的题目。");
            if (contest.getLanguageById(submission.getLanguageId()) == null)
                throw new IOException("提交 " + submission.getId() + " 的语言不在 XML 的语言列表中。");
            if (submission.getContestTime() < 0 || submission.getContestTime() >= contest.getDuration())
                warnings.add("提交 " + submission.getId() + " 超出比赛时间范围，已忽略。");
        }
        return new Loaded(source, compact(contest), warnings);
    }

    public static Prepared prepare(Loaded loaded, Set<String> starredIds, int gold, int silver, int bronze,
                                   int freezeMinutes, Path output) throws Exception {
        Objects.requireNonNull(loaded, "请先导入 XML。");
        if (gold < 0 || silver < 0 || bronze < 0) throw new IllegalArgumentException("奖牌数量不能为负数。");
        if (freezeMinutes <= 0 || freezeMinutes > loaded.durationMinutes)
            throw new IllegalArgumentException("封榜时长应大于 0，且不超过比赛总时长（" + loaded.durationMinutes + " 分钟）。");
        if (loaded.pendingCount > 0)
            throw new IllegalArgumentException("仍有 " + loaded.pendingCount + " 次提交尚未判题，请比赛结束并判题完成后重新导出 XML。");
        Set<String> stars = new HashSet<>(starredIds);
        Set<String> known = new HashSet<>(); for (TeamRow row : loaded.teams) known.add(row.id);
        if (!known.containsAll(stars)) throw new IllegalArgumentException("打星名单包含当前比赛中不存在的队伍，请重新导入或核对名单。");
        int officialCount = loaded.teams.size() - stars.size();
        if ((long)gold + silver + bronze > officialCount)
            throw new IllegalArgumentException("奖牌总数超过正式队伍数量（" + officialCount + " 队）。");
        Path feed = output.toAbsolutePath().normalize();
        if (feed.equals(loaded.source) || (Files.exists(feed) && Files.isSameFile(feed, loaded.source)))
            throw new IOException("输出文件不能覆盖原始 XML。");
        Contest contest = loaded.contest.clone(false);
        List<String> warnings = new ArrayList<>(loaded.warnings);
        for (IAward award : contest.getAwards()) contest.remove(award);
        Group starGroup = new Group(); starGroup.add("id", STAR_GROUP); starGroup.add("name", "打星队伍"); contest.add(starGroup);
        for (ITeam old : contest.getTeams()) {
            Team team = (Team)((ContestObject)old).clone();
            List<String> groups = new ArrayList<>();
            if (old.getGroupIds() != null) for (String group : old.getGroupIds()) if (!STAR_GROUP.equals(group)) groups.add(group);
            if (stars.contains(team.getId())) { groups.add(STAR_GROUP); team.setDisplayName("⭐ " + old.getActualDisplayName()); }
            team.add("group_ids", groups.toArray(new String[0])); contest.add(team);
        }
        Info info = (Info)contest.getInfo().clone();
        info.add("scoreboard_freeze_duration", RelativeTime.format(freezeMinutes * 60000L)); contest.add(info);
        State state = new State(); long start = contest.getStartTime(), end = start + contest.getDuration();
        state.setStarted(start); state.setFrozen(end - freezeMinutes * 60000L);
        state.setEnded(end); state.setFinalized(end); state.setEndOfUpdates(end); contest.add(state);
        List<ITeam> eligible = new ArrayList<>();
        for (ITeam team : contest.getOrderedTeams()) if (!stars.contains(team.getId())) eligible.add(team);
        Map<String, String> medals = new HashMap<>();
        addMedal(contest, eligible, 0, gold, "gold", "金奖", medals);
        addMedal(contest, eligible, gold, silver, "silver", "银奖", medals);
        addMedal(contest, eligible, gold + silver, bronze, "bronze", "铜奖", medals);
        if (eligible.stream().limit((long)gold + silver + bronze).anyMatch(team -> contest.getStanding(team).getNumSolved() == 0))
            warnings.add("获奖名单中包含未通过题目的队伍。");
        // Presence of an explicit empty award prevents Resolver from generating its default 4/4/4 awards.
        if (gold + silver + bronze == 0)
            contest.add(new Award(IAward.OTHER, "xcpc-no-awards", new String[0], "不设置奖项", IAward.DisplayMode.IGNORE));
        for (int boundary : new int[]{gold, gold + silver, gold + silver + bronze}) {
            if (boundary > 0 && boundary < eligible.size()) {
                IStanding left = contest.getStanding(eligible.get(boundary - 1)), right = contest.getStanding(eligible.get(boundary));
                if (left.getRank() == right.getRank()) warnings.add("第 " + left.getRank() + " 名存在并列且跨越奖牌线，当前按设置数量分配。");
            }
        }
        int frozenSubmissions = 0;
        for (ISubmission s : contest.getSubmissions()) if (s.getContestTime() >= contest.getDuration() - freezeMinutes * 60000L && s.getContestTime() < contest.getDuration()) frozenSubmissions++;
        if (frozenSubmissions == 0) warnings.add("封榜时段内没有待揭晓的提交。");
        List<ResultRow> rows = new ArrayList<>();
        for (ITeam team : contest.getOrderedTeams()) rows.add(new ResultRow(contest, team, medals.getOrDefault(team.getId(), "")));
        Files.createDirectories(feed.getParent());
        Path temporary = Files.createTempFile(feed.getParent(), "resolver-feed-", ".tmp");
        try {
            try (PrintWriter writer = new PrintWriter(Files.newBufferedWriter(temporary, StandardCharsets.UTF_8))) {
                new NDJSONFeedWriter(writer).writeContest(compact(contest));
                if (writer.checkError()) throw new IOException("无法完整写入滚榜数据。");
            }
            try { Files.move(temporary, feed, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temporary, feed, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
        return new Prepared(feed, rows, new ArrayList<>(new LinkedHashSet<>(warnings)), gold, silver, bronze);
    }

    private static void addMedal(Contest contest, List<ITeam> teams, int start, int count, String id, String citation, Map<String, String> medals) {
        if (count == 0) return;
        String[] ids = new String[count];
        for (int i = 0; i < count; i++) { ids[i] = teams.get(start + i).getId(); medals.put(ids[i], citation); }
        contest.add(new Award(IAward.MEDAL, id, ids, citation));
    }
    private static Contest compact(Contest contest) {
        return contest.clone(false, object -> contest.getObjectByTypeAndId(object.getType(), object.getId()) == object ? object : null);
    }
    private static String organization(Contest contest, ITeam team) {
        IOrganization org = contest.getOrganizationById(team.getOrganizationId());
        return org == null || org.getName() == null ? "" : org.getName();
    }
    private static List<Element> children(Element parent, String tag) {
        List<Element> result = new ArrayList<>();
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling())
            if (node instanceof Element && tag.equals(((Element)node).getTagName())) result.add((Element)node);
        return result;
    }
    private static Element child(Element parent, String tag) {
        List<Element> children = children(parent, tag); return children.isEmpty() ? null : children.get(0);
    }
    private static String value(Element parent, String tag) {
        Element child = child(parent, tag); return child == null ? "" : child.getTextContent().trim();
    }
    private static double number(String value) {
        try {
            double parsed = value.contains(":") ? RelativeTime.parse(value) / 1000.0 : Double.parseDouble(value);
            if (!Double.isFinite(parsed)) throw new IllegalArgumentException("invalid time");
            return parsed;
        } catch (Exception e) { throw new IllegalArgumentException("invalid time: " + value, e); }
    }
    private static void requireUnique(Element root, String tag) throws IOException {
        Set<String> seen = new HashSet<>();
        for (Element item : children(root, tag)) {
            String id = value(item, "id");
            if (id.isEmpty() || !seen.add(id)) throw new IOException("XML 中 " + tag + " 的 ID 缺失或重复：" + id);
        }
    }
}

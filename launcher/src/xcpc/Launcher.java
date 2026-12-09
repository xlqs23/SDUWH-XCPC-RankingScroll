package xcpc;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/** Clean, practical Chinese control desk for ICPC Resolver 2.7.1470. */
public final class Launcher extends JFrame {
    private static final Color BG = new Color(243, 246, 250);
    private static final Color CARD = Color.WHITE;
    private static final Color BORDER = new Color(224, 231, 240);
    private static final Color INK = new Color(17, 24, 39);
    private static final Color SUBTLE = new Color(100, 116, 139);
    private static final Color ACCENT = new Color(15, 118, 110);
    private static final Color ACCENT_HOVER = new Color(13, 148, 136);
    private static final Color WARN_BG = new Color(255, 251, 235);
    private static final Color WARN_BORDER = new Color(252, 211, 77);
    private static final Color WARN_INK = new Color(146, 64, 14);

    private final Path root, home;
    private final PlaceholderTextField source = new PlaceholderTextField("未选择比赛 XML（可点击右侧按钮或直接拖入文件）");
    private final PlaceholderTextField search = new PlaceholderTextField("搜索队名、学校或 ID");
    private final PlaceholderTextField schoolNameField = new PlaceholderTextField("输入学校名称（可选）");
    private final JLabel contestTitle = new JLabel("XCPC 滚榜助手");
    private final JLabel stats = new JLabel("导入 PTA 比赛 XML 后即可配置奖牌、打星与开场画面");
    private final JLabel status = new JLabel("就绪");
    private final JLabel counts = new JLabel("尚未导入比赛");
    private final JLabel logoFileLabel = new JLabel("未选择校徽");
    private final LogoPreview logoPreview = new LogoPreview();

    private final JSpinner gold = number(0, 0, 10000);
    private final JSpinner silver = number(0, 0, 10000);
    private final JSpinner bronze = number(0, 0, 10000);
    private final JSpinner freeze = number(60, 0, 10000);
    private final JComboBox<String> speed = new JComboBox<>(new String[]{"0.5 ×", "1 ×", "1.5 ×", "2 ×", "3 ×"});
    private final JComboBox<String> steps = new JComboBox<>(new String[]{"全部逐步揭晓", "前 N 名逐步揭晓", "原版自动节奏"});
    private final JSpinner stepTop = number(20, 1, StepOptions.MAX_TOP);
    private final JComboBox<String> display = new JComboBox<>();
    private final JCheckBox windowed = new JCheckBox("窗口模式（取消勾选则全屏）", true);
    private final JCheckBox onlyStars = new JCheckBox("仅看打星");

    private final FlatButton importButton = FlatButton.secondary("选择 XML");
    private final FlatButton reloadButton = FlatButton.secondary("重新加载");
    private final FlatButton helpButton = FlatButton.secondary("快捷键");
    private final FlatButton chooseLogoButton = FlatButton.secondary("选择图片");
    private final FlatButton clearLogoButton = FlatButton.secondary("清除");
    private final FlatButton markButton = FlatButton.secondary("选中打星");
    private final FlatButton clearButton = FlatButton.secondary("取消打星");
    private final FlatButton saveButton = FlatButton.secondary("保存设置");
    private final FlatButton exportButton = FlatButton.secondary("导出数据");
    private final FlatButton previewButton = FlatButton.secondary("核对排名");
    private final FlatButton startButton = FlatButton.primary("开始滚榜");

    private final JPanel warningBanner = new JPanel(new BorderLayout(8, 0));
    private final JTextArea warningText = new JTextArea();

    private final TeamModel teamModel = new TeamModel();
    private final DefaultTableModel resultModel = new DefaultTableModel(
        new String[]{"名次", "队伍 / 选手", "学校", "解题", "罚时", "奖项"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable teamTable = new JTable(teamModel);
    private final JTable resultTable = new JTable(resultModel);
    private final TableRowSorter<TeamModel> sorter = new TableRowSorter<>(teamModel);
    private final CardLayout tableCards = new CardLayout();
    private final JPanel tableContainer = new JPanel(tableCards);
    private final JPanel rosterControls = new JPanel(new BorderLayout(8, 0));
    private final TabButton rosterTabBtn = new TabButton("参赛名单", true);
    private final TabButton resultTabBtn = new TabButton("最终排名", false);
    private final Set<String> starred = new HashSet<>();

    private Path schoolLogoPath;
    private ContestService.Loaded loaded;
    private Process resolver;
    private boolean busy, restoring;

    public static void main(String[] args) {
        Path root = Paths.get(System.getProperty("xcpc.root", System.getProperty("user.dir"))).toAbsolutePath();
        try {
            Files.createDirectories(root.resolve("launcher/logs"));
            PrintStream log = new PrintStream(
                new FileOutputStream(root.resolve("launcher/logs/launcher.log").toFile(), true),
                true, StandardCharsets.UTF_8);
            System.setOut(log);
            System.setErr(log);
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            Font baseFont = new Font("Microsoft YaHei UI", Font.PLAIN, 13);
            for (Object key : Collections.list(UIManager.getDefaults().keys())) {
                if (UIManager.get(key) instanceof Font) UIManager.put(key, baseFont);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            e.printStackTrace();
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                null, "运行出错：" + e.getMessage(), "XCPC 滚榜助手", JOptionPane.ERROR_MESSAGE));
        });
        SwingUtilities.invokeLater(() -> {
            Launcher app = new Launcher(root);
            app.setVisible(true);
            if (args.length > 0) app.load(Paths.get(args[0]));
            else app.restoreLastSource();
        });
    }

    Launcher(Path root) {
        super("XCPC 滚榜助手");
        this.root = root;
        this.home = root.resolve("launcher");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (busy) return;
                saveQuietly();
                dispose();
                if (resolver == null || !resolver.isAlive()) System.exit(0);
            }
        });
        setContentPane(buildUI());
        setMinimumSize(new Dimension(1060, 700));
        setSize(1220, 810);
        setLocationRelativeTo(null);
        bindActions();
        restoreGlobalBranding();
        setReady(false);
    }

    private JPanel buildUI() {
        JPanel outer = new JPanel(new BorderLayout(0, 14));
        outer.setBackground(BG);
        outer.setBorder(new EmptyBorder(16, 20, 14, 20));

        outer.add(buildHeaderCard(), BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(16, 0));
        center.setOpaque(false);
        center.add(buildSidebarCard(), BorderLayout.WEST);
        center.add(buildWorkspaceCard(), BorderLayout.CENTER);
        outer.add(center, BorderLayout.CENTER);

        outer.add(buildFooterBar(), BorderLayout.SOUTH);
        return outer;
    }

    private JPanel buildHeaderCard() {
        CardPanel header = new CardPanel(new BorderLayout(16, 12));
        header.setBorder(new EmptyBorder(14, 18, 14, 18));

        JPanel titles = new JPanel(new BorderLayout(0, 4));
        titles.setOpaque(false);
        contestTitle.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 20));
        contestTitle.setForeground(INK);
        stats.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        stats.setForeground(SUBTLE);
        titles.add(contestTitle, BorderLayout.NORTH);
        titles.add(stats, BorderLayout.SOUTH);

        JPanel topRow = new JPanel(new BorderLayout(12, 0));
        topRow.setOpaque(false);
        topRow.add(titles, BorderLayout.CENTER);
        JPanel topRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        topRight.setOpaque(false);
        topRight.add(helpButton);
        topRow.add(topRight, BorderLayout.EAST);

        JPanel fileRow = new JPanel(new BorderLayout(8, 0));
        fileRow.setOpaque(false);
        source.setEditable(false);
        source.setBackground(new Color(248, 250, 252));
        source.setForeground(new Color(51, 65, 85));
        source.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER),
            new EmptyBorder(6, 10, 6, 10)));
        fileRow.add(source, BorderLayout.CENTER);

        JPanel fileButtons = new JPanel(new GridLayout(1, 2, 8, 0));
        fileButtons.setOpaque(false);
        fileButtons.add(reloadButton);
        fileButtons.add(importButton);
        fileRow.add(fileButtons, BorderLayout.EAST);

        header.add(topRow, BorderLayout.NORTH);
        header.add(fileRow, BorderLayout.SOUTH);
        return header;
    }

    private JComponent buildSidebarCard() {
        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(14, 16, 14, 16));

        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 0;
        gc.weightx = 1.0;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.anchor = GridBagConstraints.NORTHWEST;

        // 1. Medal settings
        body.add(sectionHeader("奖牌数量"), gc);
        gc.gridy++;
        gc.insets = new Insets(6, 0, 12, 0);
        JPanel medals = new JPanel(new GridLayout(1, 3, 8, 0));
        medals.setOpaque(false);
        medals.add(medalBox("金牌", gold, new Color(180, 116, 16)));
        medals.add(medalBox("银牌", silver, new Color(90, 108, 130)));
        medals.add(medalBox("铜牌", bronze, new Color(168, 92, 50)));
        body.add(medals, gc);

        // 2. Playback settings
        gc.gridy++;
        gc.insets = new Insets(0, 0, 0, 0);
        body.add(divider(), gc);

        gc.gridy++;
        gc.insets = new Insets(11, 0, 6, 0);
        body.add(sectionHeader("播放设置"), gc);

        gc.gridy++;
        gc.insets = new Insets(0, 0, 8, 0);
        JPanel freezeAndSpeed = new JPanel(new GridLayout(1, 2, 8, 0));
        freezeAndSpeed.setOpaque(false);
        speed.setSelectedIndex(1);
        styleInput(freeze);
        styleInput(speed);
        freezeAndSpeed.add(labeledField("封榜时长（分）", freeze));
        freezeAndSpeed.add(labeledField("播放速度", speed));
        body.add(freezeAndSpeed, gc);

        gc.gridy++;
        gc.insets = new Insets(0, 0, 8, 0);
        styleInput(steps);
        stepTop.setEditor(new JSpinner.NumberEditor(stepTop, "0"));
        stepTop.setPreferredSize(new Dimension(78, 30));
        JPanel stepRow = new JPanel(new BorderLayout(8, 0));
        stepRow.setOpaque(false);
        stepRow.add(labeledField("推进方式", steps), BorderLayout.CENTER);
        JPanel topBox = labeledField("前 N 名", stepTop);
        topBox.setPreferredSize(new Dimension(82, 50));
        stepRow.add(topBox, BorderLayout.EAST);
        body.add(stepRow, gc);

        gc.gridy++;
        gc.insets = new Insets(0, 0, 6, 0);
        populateDisplays();
        styleInput(display);
        body.add(labeledField("输出屏幕", display), gc);

        gc.gridy++;
        gc.insets = new Insets(0, 0, 11, 0);
        windowed.setOpaque(false);
        windowed.setForeground(INK);
        windowed.setFocusPainted(false);
        body.add(windowed, gc);

        // 3. School branding on opening splash screen
        gc.gridy++;
        gc.insets = new Insets(0, 0, 0, 0);
        body.add(divider(), gc);

        gc.gridy++;
        gc.insets = new Insets(11, 0, 6, 0);
        body.add(sectionHeader("开场学校标识"), gc);

        gc.gridy++;
        gc.insets = new Insets(0, 0, 8, 0);
        schoolNameField.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER),
            new EmptyBorder(6, 9, 6, 9)));
        body.add(labeledField("学校名称", schoolNameField), gc);

        gc.gridy++;
        gc.insets = new Insets(0, 0, 0, 0);
        body.add(buildLogoPicker(), gc);

        gc.gridy++;
        gc.weighty = 1.0;
        gc.fill = GridBagConstraints.BOTH;
        body.add(Box.createVerticalGlue(), gc);

        CardPanel card = new CardPanel(new BorderLayout());
        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        card.add(scroll, BorderLayout.CENTER);
        card.setPreferredSize(new Dimension(326, 500));
        return card;
    }

    private JPanel buildLogoPicker() {
        JPanel wrap = new JPanel(new BorderLayout(0, 5));
        wrap.setOpaque(false);
        JLabel title = new JLabel("学校校徽");
        title.setForeground(SUBTLE);
        title.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        wrap.add(title, BorderLayout.NORTH);

        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.add(logoPreview, BorderLayout.WEST);

        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.setOpaque(false);
        logoFileLabel.setForeground(SUBTLE);
        logoFileLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        right.add(logoFileLabel, BorderLayout.NORTH);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        btns.setOpaque(false);
        chooseLogoButton.setCompact(true);
        clearLogoButton.setCompact(true);
        btns.add(chooseLogoButton);
        btns.add(clearLogoButton);
        right.add(btns, BorderLayout.SOUTH);

        row.add(right, BorderLayout.CENTER);
        wrap.add(row, BorderLayout.CENTER);
        return wrap;
    }

    private JPanel buildWorkspaceCard() {
        CardPanel workspace = new CardPanel(new BorderLayout(0, 10));
        workspace.setBorder(new EmptyBorder(14, 16, 14, 16));

        // Unified top bar: segmented tabs on the left, search & star tools on the right
        JPanel topBar = new JPanel(new BorderLayout(14, 0));
        topBar.setOpaque(false);

        JPanel switcher = new JPanel(new GridLayout(1, 2, 4, 0));
        switcher.setBackground(new Color(241, 245, 249));
        switcher.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER),
            new EmptyBorder(3, 3, 3, 3)));
        rosterTabBtn.addActionListener(e -> selectTab(0));
        resultTabBtn.addActionListener(e -> selectTab(1));
        switcher.add(rosterTabBtn);
        switcher.add(resultTabBtn);
        topBar.add(switcher, BorderLayout.WEST);

        rosterControls.setOpaque(false);
        search.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER),
            new EmptyBorder(5, 10, 5, 10)));
        rosterControls.add(search, BorderLayout.CENTER);

        JPanel rosterActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 1));
        rosterActions.setOpaque(false);
        onlyStars.setOpaque(false);
        onlyStars.setFocusPainted(false);
        onlyStars.setForeground(INK);
        markButton.setCompact(true);
        clearButton.setCompact(true);
        rosterActions.add(onlyStars);
        rosterActions.add(markButton);
        rosterActions.add(clearButton);
        rosterControls.add(rosterActions, BorderLayout.EAST);
        topBar.add(rosterControls, BorderLayout.CENTER);
        workspace.add(topBar, BorderLayout.NORTH);

        teamTable.setRowSorter(sorter);
        configureTable(teamTable);
        teamTable.getColumnModel().getColumn(0).setMaxWidth(56);
        teamTable.getColumnModel().getColumn(0).setMinWidth(48);
        teamTable.getColumnModel().getColumn(1).setPreferredWidth(210);
        teamTable.getColumnModel().getColumn(2).setPreferredWidth(160);
        teamTable.getColumnModel().getColumn(3).setMaxWidth(76);
        teamTable.getColumnModel().getColumn(4).setMaxWidth(90);
        teamTable.getColumnModel().getColumn(5).setPreferredWidth(115);

        DefaultTableCellRenderer teamRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object v, boolean selected, boolean focus, int row, int col) {
                super.getTableCellRendererComponent(t, v, selected, focus, row, col);
                setHorizontalAlignment(col == 3 || col == 4 ? SwingConstants.CENTER : SwingConstants.LEFT);
                setBorder(new EmptyBorder(0, 8, 0, 8));
                if (!selected && loaded != null) {
                    int model = t.convertRowIndexToModel(row);
                    boolean isStar = model >= 0 && model < loaded.teams.size() && starred.contains(loaded.teams.get(model).id);
                    setForeground(isStar ? new Color(161, 98, 7) : INK);
                }
                return this;
            }
        };
        for (int c = 1; c < teamTable.getColumnCount(); c++) {
            teamTable.getColumnModel().getColumn(c).setCellRenderer(teamRenderer);
        }

        JScrollPane teamScroll = new JScrollPane(teamTable);
        teamScroll.setBorder(BorderFactory.createLineBorder(BORDER));
        teamScroll.getViewport().setBackground(Color.WHITE);

        configureTable(resultTable);
        resultTable.getColumnModel().getColumn(0).setMaxWidth(76);
        resultTable.getColumnModel().getColumn(1).setPreferredWidth(230);
        resultTable.getColumnModel().getColumn(2).setPreferredWidth(165);
        resultTable.getColumnModel().getColumn(3).setMaxWidth(76);
        resultTable.getColumnModel().getColumn(4).setMaxWidth(90);
        resultTable.getColumnModel().getColumn(5).setPreferredWidth(100);

        DefaultTableCellRenderer resultCellRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object v, boolean selected, boolean focus, int row, int col) {
                super.getTableCellRendererComponent(t, v, selected, focus, row, col);
                setHorizontalAlignment(col == 0 || col == 3 || col == 4 || col == 5 ? SwingConstants.CENTER : SwingConstants.LEFT);
                setBorder(new EmptyBorder(0, 8, 0, 8));
                setFont(new Font("Microsoft YaHei UI", col == 0 ? Font.BOLD : Font.PLAIN, 13));
                String text = v == null ? "" : String.valueOf(v);
                if (col == 1 && text.startsWith("⭐ ")) {
                    setText("<html><font face='Segoe UI Emoji' color='#D97706'>⭐</font> "
                        + escapeHtml(text.substring(2)) + "</html>");
                }
                if (!selected) {
                    setBackground(Color.WHITE);
                    setForeground(INK);
                    if (col == 5) {
                        switch (text) {
                            case "金奖" -> { setForeground(new Color(180, 83, 9)); setFont(getFont().deriveFont(Font.BOLD)); }
                            case "银奖" -> { setForeground(new Color(71, 85, 105)); setFont(getFont().deriveFont(Font.BOLD)); }
                            case "铜奖" -> { setForeground(new Color(154, 52, 18)); setFont(getFont().deriveFont(Font.BOLD)); }
                            case "打星" -> setForeground(new Color(161, 98, 7));
                        }
                    }
                }
                return this;
            }
        };
        for (int c = 0; c < resultTable.getColumnCount(); c++) {
            resultTable.getColumnModel().getColumn(c).setCellRenderer(resultCellRenderer);
        }

        JScrollPane resultScroll = new JScrollPane(resultTable);
        resultScroll.setBorder(BorderFactory.createLineBorder(BORDER));
        resultScroll.getViewport().setBackground(Color.WHITE);

        tableContainer.setOpaque(false);
        tableContainer.add(teamScroll, "roster");
        tableContainer.add(resultScroll, "result");
        workspace.add(tableContainer, BorderLayout.CENTER);

        // Conditional warning banner (hidden unless there are actual warnings)
        warningBanner.setOpaque(false);
        warningBanner.setBorder(new EmptyBorder(2, 0, 0, 0));

        JPanel warnInner = new JPanel(new BorderLayout());
        warnInner.setBackground(WARN_BG);
        warnInner.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(WARN_BORDER),
            new EmptyBorder(7, 10, 7, 10)));
        warningText.setEditable(false);
        warningText.setLineWrap(true);
        warningText.setWrapStyleWord(true);
        warningText.setOpaque(false);
        warningText.setForeground(WARN_INK);
        warningText.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        warnInner.add(warningText, BorderLayout.CENTER);

        warningBanner.add(warnInner, BorderLayout.CENTER);
        warningBanner.setVisible(false);
        workspace.add(warningBanner, BorderLayout.SOUTH);

        return workspace;
    }

    private void selectTab(int index) {
        boolean roster = index == 0;
        rosterTabBtn.setActive(roster);
        resultTabBtn.setActive(!roster);
        rosterControls.setVisible(roster);
        tableCards.show(tableContainer, roster ? "roster" : "result");
    }

    private JPanel buildFooterBar() {
        JPanel footer = new JPanel(new BorderLayout(16, 0));
        footer.setOpaque(false);

        JPanel leftInfo = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
        leftInfo.setOpaque(false);
        counts.setForeground(INK);
        counts.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 13));
        JLabel sep = new JLabel("   ·   ");
        sep.setForeground(new Color(180, 190, 204));
        status.setForeground(SUBTLE);
        status.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        leftInfo.add(counts);
        leftInfo.add(sep);
        leftInfo.add(status);
        footer.add(leftInfo, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        startButton.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        actions.add(saveButton);
        actions.add(exportButton);
        actions.add(previewButton);
        actions.add(startButton);
        footer.add(actions, BorderLayout.EAST);
        return footer;
    }

    private void populateDisplays() {
        display.removeAllItems();
        if (GraphicsEnvironment.isHeadless()) {
            display.addItem("屏幕 1");
            return;
        }
        GraphicsDevice[] screens = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
        for (int i = 0; i < screens.length; i++) {
            Rectangle b = screens[i].getDefaultConfiguration().getBounds();
            display.addItem("屏幕 " + (i + 1) + " · " + b.width + " × " + b.height);
        }
        if (display.getItemCount() == 0) display.addItem("屏幕 1");
    }

    private static JSpinner number(int value, int min, int max) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(value, min, max, 1));
        s.setEditor(new JSpinner.NumberEditor(s, "0"));
        return s;
    }

    private static void styleInput(JComponent c) {
        c.setPreferredSize(new Dimension(80, 30));
    }

    private static JLabel sectionHeader(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        l.setForeground(INK);
        return l;
    }

    private static JComponent divider() {
        JSeparator sep = new JSeparator();
        sep.setForeground(new Color(235, 240, 246));
        return sep;
    }

    private static JPanel medalBox(String text, JSpinner spinner, Color color) {
        JPanel p = new JPanel(new BorderLayout(0, 5));
        p.setOpaque(false);
        JLabel l = new JLabel("● " + text);
        l.setForeground(color);
        l.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 12));
        styleInput(spinner);
        p.add(l, BorderLayout.NORTH);
        p.add(spinner, BorderLayout.CENTER);
        return p;
    }

    private static JPanel labeledField(String text, JComponent input) {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        p.setOpaque(false);
        JLabel l = new JLabel(text);
        l.setForeground(SUBTLE);
        l.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        p.add(l, BorderLayout.NORTH);
        p.add(input, BorderLayout.CENTER);
        return p;
    }

    private static void configureTable(JTable t) {
        t.setRowHeight(33);
        t.setShowVerticalLines(false);
        t.setShowHorizontalLines(true);
        t.setGridColor(new Color(241, 245, 249));
        t.setIntercellSpacing(new Dimension(0, 1));
        t.setFillsViewportHeight(true);
        t.setSelectionBackground(new Color(220, 242, 239));
        t.setSelectionForeground(INK);
        JTableHeader header = t.getTableHeader();
        header.setReorderingAllowed(false);
        header.setPreferredSize(new Dimension(header.getPreferredSize().width, 34));
        header.setBackground(new Color(248, 250, 252));
        header.setForeground(new Color(71, 85, 105));
        header.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 12));
    }

    private void bindActions() {
        importButton.addActionListener(e -> {
            JFileChooser f = xmlChooser();
            if (f.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                load(f.getSelectedFile().toPath());
            }
        });
        reloadButton.addActionListener(e -> {
            if (!source.getText().isBlank()) load(Paths.get(source.getText()));
        });
        helpButton.addActionListener(e -> showHelp());

        chooseLogoButton.addActionListener(e -> {
            JFileChooser f = logoChooser();
            if (f.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                setSchoolLogo(f.getSelectedFile().toPath(), true);
            }
        });
        clearLogoButton.addActionListener(e -> setSchoolLogo(null, true));

        previewButton.addActionListener(e -> prepare(false, null));
        startButton.addActionListener(e -> prepare(true, null));
        exportButton.addActionListener(e -> {
            JFileChooser f = new JFileChooser(root.toFile());
            f.setSelectedFile(new File("滚榜数据.ndjson"));
            if (f.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                Path p = f.getSelectedFile().toPath();
                if (loaded != null && p.toAbsolutePath().normalize().equals(loaded.source.toAbsolutePath().normalize())) {
                    error(new IllegalArgumentException("导出位置不能覆盖原 XML 文件。"));
                    return;
                }
                if (Files.exists(p) && JOptionPane.showConfirmDialog(
                    this, "覆盖已存在的文件？", "导出数据", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
                    return;
                }
                prepare(false, p);
            }
        });
        saveButton.addActionListener(e -> {
            try {
                if (loaded != null) commitNumbers();
                saveAllSettings();
                status.setText("设置已保存");
            } catch (Exception ex) {
                error(ex);
            }
        });
        markButton.addActionListener(e -> setSelectedStars(true));
        clearButton.addActionListener(e -> setSelectedStars(false));

        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { filter(); }
            @Override public void removeUpdate(DocumentEvent e) { filter(); }
            @Override public void changedUpdate(DocumentEvent e) { filter(); }
        });
        onlyStars.addActionListener(e -> filter());

        ChangeListener changed = e -> dirty();
        gold.addChangeListener(changed);
        silver.addChangeListener(changed);
        bronze.addChangeListener(changed);
        freeze.addChangeListener(changed);
        steps.addActionListener(e -> updateStepInput());

        TransferHandler drop = new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport s) {
                return !busy && s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }
            @Override
            public boolean importData(TransferSupport s) {
                try {
                    List<?> files = (List<?>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (files.size() != 1) throw new IllegalArgumentException("请一次拖入一个文件。");
                    Path dropped = ((File) files.get(0)).toPath();
                    if (SchoolBranding.isSupportedImageFile(dropped)) {
                        setSchoolLogo(dropped, true);
                    } else {
                        load(dropped);
                    }
                    return true;
                } catch (Exception ex) {
                    error(ex);
                    return false;
                }
            }
        };
        source.setTransferHandler(drop);
        logoPreview.setTransferHandler(drop);
        getRootPane().setTransferHandler(drop);

        getRootPane().registerKeyboardAction(
            e -> { if (!busy) importButton.doClick(); },
            KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.CTRL_DOWN_MASK),
            JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(
            e -> { if (saveButton.isEnabled()) saveButton.doClick(); },
            KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK),
            JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(
            e -> { if (startButton.isEnabled()) startButton.doClick(); },
            KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0),
            JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    private JFileChooser xmlChooser() {
        File dir = loaded == null ? root.toFile() : loaded.source.getParent().toFile();
        JFileChooser f = new JFileChooser(dir);
        f.setFileFilter(new FileNameExtensionFilter("PTA 比赛 XML (*.xml)", "xml"));
        return f;
    }

    private JFileChooser logoChooser() {
        File dir = schoolLogoPath != null && schoolLogoPath.getParent() != null
            ? schoolLogoPath.getParent().toFile()
            : (loaded != null ? loaded.source.getParent().toFile() : root.toFile());
        JFileChooser f = new JFileChooser(dir);
        f.setFileFilter(new FileNameExtensionFilter("校徽图片 (*.png, *.svg, *.jpg, *.jpeg, *.bmp, *.gif)",
            "png", "svg", "jpg", "jpeg", "bmp", "gif"));
        return f;
    }

    private void setSchoolLogo(Path path, boolean userAction) {
        if (path == null) {
            schoolLogoPath = null;
            logoPreview.setImage(null);
            logoFileLabel.setText("未选择校徽");
            logoFileLabel.setToolTipText(null);
            clearLogoButton.setEnabled(false);
            if (userAction && !restoring) status.setText("已清除校徽");
            return;
        }
        try {
            Path normalized = path.toAbsolutePath().normalize();
            BufferedImage preview = SchoolBranding.loadLogo(normalized, 36, 36);
            schoolLogoPath = normalized;
            logoPreview.setImage(preview);
            logoFileLabel.setText(normalized.getFileName().toString());
            logoFileLabel.setToolTipText(normalized.toString());
            clearLogoButton.setEnabled(!busy);
            if (userAction && !restoring) status.setText("已加载校徽：" + normalized.getFileName());
        } catch (Exception e) {
            if (userAction) error(e);
        }
    }

    private void load(Path path) {
        if (busy) return;
        saveQuietly();
        work("正在读取比赛数据…", () -> ContestService.load(path), data -> {
            loaded = data;
            source.setText(path.toAbsolutePath().toString());
            source.setToolTipText(path.toAbsolutePath().toString());
            contestTitle.setText(data.title);
            contestTitle.setToolTipText(data.title);

            String summary = data.teams.size() + " 支队伍  ·  " + data.problemCount + " 道题目  ·  "
                + data.submissionCount + " 次提交  ·  时长 " + data.durationMinutes + " 分钟";
            if (data.pendingCount > 0) summary += "  ·  待判 " + data.pendingCount;
            stats.setText(summary);

            restoring = true;
            starred.clear();
            for (var team : data.teams) if (team.starred) starred.add(team.id);
            gold.setValue(0);
            silver.setValue(0);
            bronze.setValue(0);
            freeze.setValue(data.freezeMinutes);
            steps.setSelectedIndex(StepOptions.ALL);
            stepTop.setValue(20);
            restoreProfile();
            restoring = false;

            search.setText("");
            onlyStars.setSelected(false);
            teamModel.fireTableDataChanged();
            resultModel.setRowCount(0);
            selectTab(0);
            filter();
            updateCounts();
            showNotices(data.warnings);
            status.setText("已加载比赛数据");
            saveQuietly();
        });
    }

    private void commitNumbers() throws Exception {
        for (JSpinner s : List.of(gold, silver, bronze, freeze)) s.commitEdit();
        if (steps.getSelectedIndex() == StepOptions.TOP) {
            stepTop.setValue(StepOptions.parseTop(((JSpinner.NumberEditor) stepTop.getEditor()).getTextField().getText()));
        }
    }

    private int value(JSpinner spinner) {
        return ((Number) spinner.getValue()).intValue();
    }

    private void prepare(boolean launch, Path export) {
        if (loaded == null || busy) return;
        if (launch && resolver != null && resolver.isAlive()) {
            JOptionPane.showMessageDialog(this, "滚榜窗口已在运行（按 Ctrl + Q 可关闭当前滚榜画面）。");
            return;
        }
        try {
            commitNumbers();
            saveAllSettings();
        } catch (Exception e) {
            error(e);
            return;
        }
        final ContestService.Loaded data = loaded;
        final Set<String> stars = Set.copyOf(starred);
        final int g = value(gold), s = value(silver), b = value(bronze), f = value(freeze);
        Path output = export != null ? export
            : launch ? home.resolve("sessions/" + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").format(LocalDateTime.now()) + "/events.ndjson")
            : home.resolve("work/preview.ndjson");

        work("正在计算正式名次与生成滚榜数据…", () -> ContestService.prepare(data, stars, g, s, b, f, output), prepared -> {
            resultModel.setRowCount(0);
            for (var row : prepared.rows) {
                resultModel.addRow(new Object[]{
                    row.rank, row.name, row.organization, row.solved, row.penaltyMinutes,
                    row.starred ? "打星" : row.award
                });
            }
            showNotices(prepared.warnings);
            selectTab(1);
            status.setText("金牌 " + prepared.goldCount + " / 银牌 " + prepared.silverCount + " / 铜牌 " + prepared.bronzeCount
                + (export != null ? "  ·  已导出：" + prepared.feed.getFileName() : ""));
            if (launch) {
                try { startResolver(prepared); }
                catch (Exception ex) { error(ex); }
            }
        });
    }

    private void startResolver(ContestService.Prepared prepared) throws IOException {
        Path feed = prepared.feed;
        Path log = feed.getParent().resolve("resolver.log");
        String cp = home.resolve("compatibility.jar") + File.pathSeparator
            + home.resolve("xcpc-launcher.jar") + File.pathSeparator
            + root.resolve("resolver-2.7.1470/lib") + File.separator + "*";
        List<String> cmd = new ArrayList<>(List.of(
            Paths.get(System.getProperty("java.home"), "bin", "javaw.exe").toString(),
            "-Xmx4096m", "-Dfile.encoding=UTF-8", "-cp", cp,
            "org.icpc.tools.resolver.Resolver",
            feed.toAbsolutePath().toString(),
            "--display", String.valueOf(display.getSelectedIndex() + 1) + (windowed.isSelected() ? "e" : ""),
            "--speed", new String[]{"0.5", "1", "1.5", "2", "3"}[speed.getSelectedIndex()]));
        int stepRows = new StepOptions(steps.getSelectedIndex(), value(stepTop))
            .resolverRows(prepared.rows.stream().map(row -> row.rank).toList());
        if (stepRows == 0) {
            throw new IllegalArgumentException("当前无正式参赛队伍，推进方式请选择“全部逐步揭晓”或“原版自动节奏”。");
        }
        if (stepRows > 0) {
            cmd.add("--singleStep");
            cmd.add(String.valueOf(stepRows));
        }
        ProcessBuilder process = new ProcessBuilder(cmd)
            .directory(root.toFile())
            .redirectErrorStream(true)
            .redirectOutput(log.toFile());
        applyResolverFont(process);
        applySchoolBranding(process, schoolNameField.getText(), schoolLogoPath);

        resolver = process.start();
        Process current = resolver;
        long started = System.currentTimeMillis();
        startButton.setEnabled(false);
        status.setText("滚榜运行中（点击滚榜画面后按空格推进，Ctrl + Q 退出）");

        current.onExit().thenAccept(p -> SwingUtilities.invokeLater(() -> {
            if (resolver == current) {
                resolver = null;
                startButton.setEnabled(!busy && loaded != null);
                if (p.exitValue() != 0 || System.currentTimeMillis() - started < 2500) {
                    error(new IOException("滚榜画面异常退出，请查看日志：\n" + log + "\n" + tail(log)));
                } else {
                    status.setText("滚榜已结束");
                }
                if (!isDisplayable()) System.exit(0);
            }
        }));
    }

    private static void applyResolverFont(ProcessBuilder process) {
        if (process.environment().containsKey("ICPC_FONT")) return;
        Font font = org.icpc.tools.presentation.contest.internal.ICPCFont.getMasterFont();
        if (font == null || !font.canDisplay('中') || !font.canDisplay('文')) {
            process.environment().put("ICPC_FONT", "Microsoft YaHei");
        }
    }

    static void applySchoolBranding(ProcessBuilder process, String schoolName, Path schoolLogo) {
        String trimmedName = schoolName == null ? "" : schoolName.strip();
        if (!trimmedName.isEmpty()) {
            process.environment().put(SchoolBranding.ENV_NAME, trimmedName);
        } else {
            process.environment().remove(SchoolBranding.ENV_NAME);
        }
        if (schoolLogo != null && Files.isRegularFile(schoolLogo)) {
            process.environment().put(SchoolBranding.ENV_LOGO, schoolLogo.toAbsolutePath().normalize().toString());
        } else {
            process.environment().remove(SchoolBranding.ENV_LOGO);
        }
    }

    private static String tail(Path p) {
        try {
            List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
            return String.join("\n", lines.subList(Math.max(0, lines.size() - 8), lines.size()));
        } catch (Exception e) {
            return "";
        }
    }

    private <T> void work(String message, Callable<T> task, Consumer<T> success) {
        busy = true;
        setReady(false);
        status.setText(message);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.call(); }
            @Override protected void done() {
                busy = false;
                setCursor(Cursor.getDefaultCursor());
                try {
                    success.accept(get());
                } catch (Exception e) {
                    Throwable t = e;
                    while (t.getCause() != null) t = t.getCause();
                    error(t);
                } finally {
                    setReady(loaded != null);
                }
            }
        }.execute();
    }

    private void setReady(boolean ready) {
        importButton.setEnabled(!busy);
        reloadButton.setEnabled(!busy && !source.getText().isBlank());
        helpButton.setEnabled(!busy);
        saveButton.setEnabled(!busy);
        schoolNameField.setEnabled(!busy);
        chooseLogoButton.setEnabled(!busy);
        clearLogoButton.setEnabled(!busy && schoolLogoPath != null);

        for (JComponent c : List.of(previewButton, exportButton, markButton, clearButton,
            teamTable, gold, silver, bronze, freeze, speed, steps, display, windowed, search, onlyStars)) {
            c.setEnabled(ready && !busy);
        }
        updateStepInput();
        startButton.setEnabled(ready && !busy && (resolver == null || !resolver.isAlive()));
    }

    private void updateStepInput() {
        stepTop.setEnabled(loaded != null && !busy && steps.getSelectedIndex() == StepOptions.TOP);
    }

    private void filter() {
        String q = search.getText().strip().toLowerCase(Locale.ROOT);
        sorter.setRowFilter(new RowFilter<>() {
            @Override
            public boolean include(Entry<? extends TeamModel, ? extends Integer> entry) {
                if (loaded == null) return false;
                var t = loaded.teams.get(entry.getIdentifier());
                return (!onlyStars.isSelected() || starred.contains(t.id))
                    && (t.name + " " + t.organization + " " + t.id).toLowerCase(Locale.ROOT).contains(q);
            }
        });
        updateCounts();
    }

    private void setSelectedStars(boolean star) {
        if (loaded == null) return;
        int[] selected = teamTable.getSelectedRows();
        List<String> ids = new ArrayList<>();
        for (int i : selected) ids.add(loaded.teams.get(teamTable.convertRowIndexToModel(i)).id);
        for (String id : ids) {
            if (star) starred.add(id);
            else starred.remove(id);
        }
        teamModel.fireTableDataChanged();
        filter();
        dirty();
        updateCounts();
    }

    private void dirty() {
        if (restoring || loaded == null) return;
        resultModel.setRowCount(0);
        status.setText("配置已更新");
        updateCounts();
    }

    private void updateCounts() {
        if (loaded != null) {
            counts.setText("正式 " + (loaded.teams.size() - starred.size()) + " 队  ·  打星 "
                + starred.size() + " 队  ·  显示 " + teamTable.getRowCount() + " 队");
        }
    }

    private void showNotices(List<String> warnings) {
        if (warnings == null || warnings.isEmpty()) {
            warningText.setText("");
            warningBanner.setVisible(false);
        } else {
            warningText.setText(String.join("\n", warnings));
            warningText.setCaretPosition(0);
            warningBanner.setVisible(true);
        }
        warningBanner.revalidate();
    }

    private Path profilePath() throws Exception {
        String id = loaded.contestId == null || loaded.contestId.isBlank() ? loaded.title : loaded.contestId;
        String digest = HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8))).substring(0, 20);
        return home.resolve("profiles/" + digest + ".properties");
    }

    private void saveAllSettings() throws Exception {
        Path lastFile = home.resolve("last.properties");
        Properties last = readProperties(lastFile);
        if (loaded != null) {
            last.setProperty("source", loaded.source.toAbsolutePath().toString());
        }
        String sName = schoolNameField.getText().strip();
        String sLogo = schoolLogoPath == null ? "" : schoolLogoPath.toAbsolutePath().normalize().toString();
        last.setProperty("schoolName", sName);
        last.setProperty("schoolLogo", sLogo);
        writeProperties(lastFile, last);

        if (loaded == null) return;
        Properties p = new Properties();
        p.setProperty("contest", loaded.title);
        p.setProperty("gold", gold.getValue().toString());
        p.setProperty("silver", silver.getValue().toString());
        p.setProperty("bronze", bronze.getValue().toString());
        p.setProperty("freeze", freeze.getValue().toString());
        p.setProperty("starred", String.join(",", new TreeSet<>(starred)));
        p.setProperty("speed", String.valueOf(speed.getSelectedIndex()));
        new StepOptions(steps.getSelectedIndex(), value(stepTop)).save(p);
        p.setProperty("display", String.valueOf(display.getSelectedIndex()));
        p.setProperty("windowed", String.valueOf(windowed.isSelected()));
        p.setProperty("schoolName", sName);
        p.setProperty("schoolLogo", sLogo);
        writeProperties(profilePath(), p);
    }

    private static void writeProperties(Path path, Properties p) throws IOException {
        Files.createDirectories(path.getParent());
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            p.store(w, "XCPC Resolver Assistant");
        }
        try {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Properties readProperties(Path path) throws IOException {
        Properties p = new Properties();
        if (Files.exists(path)) {
            try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                p.load(r);
            }
        }
        return p;
    }

    private void restoreGlobalBranding() {
        try {
            Properties last = readProperties(home.resolve("last.properties"));
            restoring = true;
            if (last.containsKey("schoolName")) {
                schoolNameField.setText(last.getProperty("schoolName", ""));
            }
            String logo = last.getProperty("schoolLogo", "").strip();
            if (!logo.isEmpty() && Files.isRegularFile(Paths.get(logo))) {
                setSchoolLogo(Paths.get(logo), false);
            } else {
                setSchoolLogo(null, false);
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            restoring = false;
        }
    }

    private void restoreProfile() {
        try {
            Properties p = readProperties(profilePath());
            if (p.isEmpty()) return;
            gold.setValue(setting(p, "gold", 0, 0, 10000));
            silver.setValue(setting(p, "silver", 0, 0, 10000));
            bronze.setValue(setting(p, "bronze", 0, 0, 10000));
            freeze.setValue(setting(p, "freeze", loaded.freezeMinutes, 0, loaded.durationMinutes));

            Set<String> known = new HashSet<>();
            for (var t : loaded.teams) known.add(t.id);
            if (p.containsKey("starred")) {
                starred.clear();
                for (String id : p.getProperty("starred", "").split(",")) {
                    if (known.contains(id)) starred.add(id);
                }
            }
            speed.setSelectedIndex(setting(p, "speed", 1, 0, 4));
            StepOptions savedSteps = StepOptions.restore(p);
            steps.setSelectedIndex(savedSteps.mode());
            stepTop.setValue(savedSteps.topRanks());
            display.setSelectedIndex(setting(p, "display", 0, 0, Math.max(0, display.getItemCount() - 1)));
            windowed.setSelected(Boolean.parseBoolean(p.getProperty("windowed", "true")));

            if (p.containsKey("schoolName")) {
                schoolNameField.setText(p.getProperty("schoolName", ""));
            }
            if (p.containsKey("schoolLogo")) {
                String logo = p.getProperty("schoolLogo", "").strip();
                if (!logo.isEmpty() && Files.isRegularFile(Paths.get(logo))) {
                    setSchoolLogo(Paths.get(logo), false);
                } else if (logo.isEmpty()) {
                    setSchoolLogo(null, false);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static int setting(Properties p, String name, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(p.getProperty(name))));
        } catch (Exception e) {
            return fallback;
        }
    }

    private void saveQuietly() {
        try {
            if (loaded != null) commitNumbers();
            saveAllSettings();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void restoreLastSource() {
        try {
            String last = readProperties(home.resolve("last.properties")).getProperty("source", "");
            if (!last.isBlank() && Files.isRegularFile(Paths.get(last))) {
                load(Paths.get(last));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void error(Throwable e) {
        e.printStackTrace();
        status.setText("操作未完成：" + e.getMessage());
        JTextArea text = new JTextArea(e.getMessage() == null ? e.toString() : e.getMessage(), 6, 54);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setEditable(false);
        JOptionPane.showMessageDialog(this, new JScrollPane(text), "提示", JOptionPane.ERROR_MESSAGE);
    }

    private void showHelp() {
        String html = "<html><body style='font-family:Microsoft YaHei UI;font-size:10pt;color:#1E293B;width:360px;'>"
            + "<div style='font-weight:bold;font-size:11pt;margin-bottom:6px;'>滚榜画面快捷键（先点击滚榜窗口获取焦点）</div>"
            + "<table cellpadding='3' cellspacing='0' width='100%'>"
            + "<tr><td width='46%'><b>空格 / F / PgDn</b></td><td>前进一步</td></tr>"
            + "<tr><td><b>B / R / PgUp</b></td><td>后退一步</td></tr>"
            + "<tr><td><b>2 / 1</b></td><td>无延迟快进 / 快退一步</td></tr>"
            + "<tr><td><b>0</b></td><td>回到初始画面</td></tr>"
            + "<tr><td><b>↑ / +</b> 、 <b>↓ / -</b></td><td>加速 、 减速（<b>J</b> 恢复原速）</td></tr>"
            + "<tr><td><b>I</b> / <b>P</b></td><td>切换提交详情 / 暂停自动滚动</td></tr>"
            + "<tr><td><b>Ctrl + Q</b></td><td>退出滚榜画面</td></tr>"
            + "</table>"
            + "<div style='font-weight:bold;font-size:11pt;margin-top:10px;margin-bottom:4px;'>助手窗口快捷键</div>"
            + "<div><b>Ctrl + O</b> 选择 XML　·　<b>Ctrl + S</b> 保存设置　·　<b>F5</b> 开始滚榜</div>"
            + "</body></html>";
        JOptionPane.showMessageDialog(this, new JLabel(html), "快捷键速查", JOptionPane.PLAIN_MESSAGE);
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private final class TeamModel extends AbstractTableModel {
        private final String[] columns = {"打星", "队伍 / 选手", "学校", "解题", "罚时", "队伍 ID"};
        @Override public int getRowCount() { return loaded == null ? 0 : loaded.teams.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int c) { return columns[c]; }
        @Override public Class<?> getColumnClass(int c) {
            return c == 0 ? Boolean.class : c == 3 ? Integer.class : c == 4 ? Long.class : String.class;
        }
        @Override public boolean isCellEditable(int r, int c) { return c == 0 && !busy; }
        @Override public Object getValueAt(int r, int c) {
            var t = loaded.teams.get(r);
            return switch (c) {
                case 0 -> starred.contains(t.id);
                case 1 -> t.name;
                case 2 -> t.organization;
                case 3 -> t.solved;
                case 4 -> t.penaltyMinutes;
                default -> t.id;
            };
        }
        @Override public void setValueAt(Object v, int r, int c) {
            String id = loaded.teams.get(r).id;
            if (Boolean.TRUE.equals(v)) starred.add(id);
            else starred.remove(id);
            fireTableRowsUpdated(r, r);
            filter();
            dirty();
            updateCounts();
        }
    }

    /** Clean white rounded card container. */
    private static final class CardPanel extends JPanel {
        CardPanel(LayoutManager layout) {
            super(layout);
            setOpaque(false);
        }
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g2.setColor(CARD);
            g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 12, 12));
            g2.setColor(BORDER);
            g2.draw(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 12, 12));
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Dark preview tile matching the Resolver opening backdrop. */
    private static final class LogoPreview extends JComponent {
        private BufferedImage image;

        LogoPreview() {
            Dimension d = new Dimension(48, 48);
            setPreferredSize(d);
            setMinimumSize(d);
            setToolTipText("支持拖入 PNG / SVG / JPG 校徽图片");
        }

        void setImage(BufferedImage img) {
            this.image = img;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            int w = getWidth(), h = getHeight();
            g2.setColor(new Color(15, 23, 42));
            g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 10, 10));
            g2.setColor(new Color(51, 65, 85));
            g2.draw(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 10, 10));
            if (image != null) {
                int x = (w - image.getWidth()) / 2;
                int y = (h - image.getHeight()) / 2;
                g2.drawImage(image, x, y, null);
            } else {
                g2.setColor(new Color(148, 163, 184));
                g2.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
                FontMetrics fm = g2.getFontMetrics();
                String label = "校徽";
                g2.drawString(label, (w - fm.stringWidth(label)) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
            }
            g2.dispose();
        }
    }

    /** Text field with cross-LAF placeholder rendering. */
    private static final class PlaceholderTextField extends JTextField {
        private final String placeholder;

        PlaceholderTextField(String placeholder) {
            this.placeholder = placeholder;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getText().isEmpty() && placeholder != null && !placeholder.isEmpty()) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(new Color(148, 163, 184));
                g2.setFont(getFont());
                Insets in = getInsets();
                FontMetrics fm = g2.getFontMetrics();
                int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(placeholder, in.left + 2, y);
                g2.dispose();
            }
        }
    }

    /** Segmented pill button for switching between Roster and Final Rankings. */
    private static final class TabButton extends JButton {
        private boolean active;

        TabButton(String text, boolean active) {
            super(text);
            this.active = active;
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(new EmptyBorder(5, 14, 5, 14));
            setFont(new Font("Microsoft YaHei UI", active ? Font.BOLD : Font.PLAIN, 13));
        }

        void setActive(boolean active) {
            this.active = active;
            setFont(new Font("Microsoft YaHei UI", active ? Font.BOLD : Font.PLAIN, 13));
            repaint();
        }

        @Override
        public Color getForeground() {
            return active ? INK : SUBTLE;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (active) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 6, 6));
                g2.setColor(new Color(220, 228, 238));
                g2.draw(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 6, 6));
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    /** Modern flat rounded button that renders consistently across Windows system LookAndFeel. */
    private static final class FlatButton extends JButton {
        private final boolean primary;
        private boolean hover;

        private FlatButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(new Font("Microsoft YaHei UI", primary ? Font.BOLD : Font.PLAIN, 13));
            setBorder(new EmptyBorder(7, 15, 7, 15));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        static FlatButton primary(String text) { return new FlatButton(text, true); }
        static FlatButton secondary(String text) { return new FlatButton(text, false); }

        void setCompact(boolean compact) {
            setBorder(compact ? new EmptyBorder(4, 11, 4, 11) : new EmptyBorder(7, 15, 7, 15));
            setFont(new Font("Microsoft YaHei UI", Font.PLAIN, compact ? 12 : 13));
        }

        @Override
        public Color getForeground() {
            if (primary) return Color.WHITE;
            return isEnabled() ? INK : new Color(160, 174, 192);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean enabled = isEnabled();
            if (primary) {
                Color fill = !enabled ? new Color(165, 198, 195)
                    : getModel().isPressed() ? new Color(11, 93, 86)
                    : hover ? ACCENT_HOVER : ACCENT;
                g2.setColor(fill);
                g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 8, 8));
            } else {
                Color fill = !enabled ? new Color(248, 250, 252)
                    : getModel().isPressed() ? new Color(226, 232, 240)
                    : hover ? new Color(241, 245, 249) : Color.WHITE;
                g2.setColor(fill);
                g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 8, 8));
                g2.setColor(enabled ? new Color(203, 213, 225) : new Color(226, 232, 240));
                g2.draw(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 8, 8));
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }
}

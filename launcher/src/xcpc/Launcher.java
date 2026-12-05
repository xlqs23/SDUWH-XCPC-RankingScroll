package xcpc;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.*;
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

/** Chinese control desk. Rendering and animation remain in the bundled ICPC Resolver. */
public final class Launcher extends JFrame {
    private static final Color BG = new Color(244,246,250), INK = new Color(24,39,59), ACCENT = new Color(14,119,125);
    private final Path root, home;
    private final JTextField source = new JTextField(), search = new JTextField();
    private final JLabel contestTitle = new JLabel("导入比赛，准备揭晓"), stats = new JLabel("支持 PTA 导出的比赛 XML，可拖入文件"), status = new JLabel("请选择比赛结束后导出的 XML 文件。"), counts = new JLabel("尚未导入名单");
    private final JSpinner gold = number(0,0,10000), silver = number(0,0,10000), bronze = number(0,0,10000), freeze = number(60,0,10000);
    private final JComboBox<String> speed = new JComboBox<>(new String[]{"0.5 ×","1 ×","1.5 ×","2 ×","3 ×"});
    private final JComboBox<String> steps = new JComboBox<>(new String[]{"全部逐步揭晓","前 N 名逐步揭晓（自定义）","按原版节奏推进"});
    private final JSpinner stepTop = number(20,1,StepOptions.MAX_TOP);
    private final JComboBox<String> display = new JComboBox<>();
    private final JCheckBox windowed = new JCheckBox("窗口彩排（取消勾选为全屏）",true), onlyStars = new JCheckBox("仅看打星");
    private final JButton importButton = new JButton("选择 XML"), reloadButton = new JButton("重新导入"), previewButton = new JButton("核对名次与奖牌"), exportButton = new JButton("导出滚榜文件"), startButton = new JButton("开始滚榜"), saveButton = new JButton("保存设置"), markButton = new JButton("选中队伍打星"), clearButton = new JButton("取消选中打星");
    private final JTextArea notices = new JTextArea(3,32);
    private final TeamModel teamModel = new TeamModel();
    private final DefaultTableModel resultModel = new DefaultTableModel(new String[]{"正式名次","队伍 / 选手","解题","罚时（分）","奖项"},0) { public boolean isCellEditable(int r,int c){return false;} };
    private final JTable teamTable = new JTable(teamModel), resultTable = new JTable(resultModel);
    private final TableRowSorter<TeamModel> sorter = new TableRowSorter<>(teamModel);
    private final JTabbedPane tabs = new JTabbedPane();
    private final Set<String> starred = new HashSet<>();
    private ContestService.Loaded loaded;
    private Process resolver;
    private boolean busy, restoring;

    public static void main(String[] args) {
        Path root = Paths.get(System.getProperty("xcpc.root",System.getProperty("user.dir"))).toAbsolutePath();
        try {
            Files.createDirectories(root.resolve("launcher/logs"));
            PrintStream log = new PrintStream(new FileOutputStream(root.resolve("launcher/logs/launcher.log").toFile(),true),true,StandardCharsets.UTF_8);
            System.setOut(log); System.setErr(log);
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
            Font font = new Font("Microsoft YaHei UI",Font.PLAIN,13);
            for(Object key : Collections.list(UIManager.getDefaults().keys())) if(UIManager.get(key) instanceof Font) UIManager.put(key,font);
            UIManager.put("control",BG); UIManager.put("nimbusBase",new Color(160,176,188)); UIManager.put("nimbusSelectionBackground",ACCENT);
        } catch(Exception e) { e.printStackTrace(); }
        Thread.setDefaultUncaughtExceptionHandler((t,e)->{e.printStackTrace(); SwingUtilities.invokeLater(()->JOptionPane.showMessageDialog(null,"程序遇到问题："+e.getMessage()+"\n详见 launcher/logs/launcher.log","滚榜助手",JOptionPane.ERROR_MESSAGE));});
        SwingUtilities.invokeLater(()->{Launcher app = new Launcher(root);app.setVisible(true); if(args.length>0) app.load(Paths.get(args[0])); else app.restoreLastSource();});
    }

    Launcher(Path root) {
        super("XCPC 滚榜助手 · ICPC Resolver 2.7.1470");
        this.root=root; home=root.resolve("launcher");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter(){public void windowClosing(WindowEvent e){if(busy)return;saveQuietly();dispose(); if(resolver==null || !resolver.isAlive())System.exit(0);}});
        setContentPane(buildUI()); applyFonts(getContentPane());
        setMinimumSize(new Dimension(1080,740)); setSize(1220,850);setLocationRelativeTo(null);
        bindActions(); setReady(false);
    }
    private JPanel buildUI(){
        JPanel outer=new JPanel(new BorderLayout(0,16)); outer.setBackground(BG);outer.setBorder(new EmptyBorder(20,24,18,24));
        JPanel heading=new JPanel(new BorderLayout()); heading.setOpaque(false);
        JPanel titles=new JPanel(new GridLayout(2,1,0,7));titles.setOpaque(false);
        contestTitle.setFont(new Font("Microsoft YaHei UI",Font.BOLD,23));contestTitle.setForeground(INK);stats.setForeground(new Color(90,106,126));titles.add(contestTitle);titles.add(stats);heading.add(titles);
        JButton help=new JButton("快捷键 / 使用帮助");help.addActionListener(e->showHelp());JPanel helpWrap=new JPanel(new FlowLayout(FlowLayout.RIGHT,0,0));helpWrap.setOpaque(false);helpWrap.add(help);heading.add(helpWrap,BorderLayout.EAST);
        JPanel top=new JPanel(new BorderLayout(0,14));top.setOpaque(false);top.add(heading,BorderLayout.NORTH);
        JPanel file=new JPanel(new BorderLayout(8,0));file.setOpaque(false);source.setEditable(false);source.setToolTipText("原 XML 只读；可把 XML 文件拖到此处");file.add(source);
        JPanel fileButtons=new JPanel(new FlowLayout(FlowLayout.RIGHT,4,0));fileButtons.setOpaque(false);fileButtons.add(reloadButton);fileButtons.add(importButton);file.add(fileButtons,BorderLayout.EAST);top.add(file,BorderLayout.SOUTH);outer.add(top,BorderLayout.NORTH);

        JPanel settings=new JPanel();settings.setLayout(new BoxLayout(settings,BoxLayout.Y_AXIS));settings.setBorder(new EmptyBorder(16,18,16,18));settings.setBackground(Color.WHITE);
        settings.add(section("奖牌设置"));settings.add(hint("填写每种奖牌的数量，打星不占名额。"));settings.add(Box.createVerticalStrut(10));
        JPanel medals=new JPanel(new GridLayout(1,3,10,0));medals.setOpaque(false);medals.add(medal("金牌",gold,new Color(164,111,19)));medals.add(medal("银牌",silver,new Color(98,116,140)));medals.add(medal("铜牌",bronze,new Color(165,97,61)));medals.setMaximumSize(new Dimension(400,65));settings.add(medals);settings.add(Box.createVerticalStrut(12));
        settings.add(hint("0 表示不颁发该奖；并列跨奖牌线会提示。"));settings.add(Box.createVerticalStrut(18));settings.add(section("播放设置"));
        settings.add(field("结束前封榜（分钟）",freeze));settings.add(field("推进方式",steps));
        stepTop.setEditor(new JSpinner.NumberEditor(stepTop,"0"));stepTop.setToolTipText("按最终正式名次计算，打星不占名额，并列名次一起揭晓。");settings.add(field("逐步揭晓范围：前多少名",stepTop));
        speed.setSelectedIndex(1);settings.add(field("播放速度",speed));
        GraphicsDevice[] screens=GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();for(int i=0;i<screens.length;i++){Rectangle b=screens[i].getDefaultConfiguration().getBounds();display.addItem("屏幕 "+(i+1)+" · "+b.width+" × "+b.height);}settings.add(field("播放屏幕",display));
        windowed.setOpaque(false);windowed.setAlignmentX(LEFT_ALIGNMENT);settings.add(windowed);settings.add(Box.createVerticalStrut(18));settings.add(section("播放时的快捷键"));
        settings.add(hint("空格 / F / PgDn　前进一步"));settings.add(hint("B / R / PgUp　　 后退一步"));settings.add(hint("2 / 1　　　　　 快进 / 快退"));settings.add(hint("↑ / ↓　　　　　加速 / 减速"));settings.add(hint("0 重新开始　　 Ctrl + Q 退出"));settings.add(Box.createVerticalStrut(8));settings.add(hint("先点击滚榜窗口，让键盘焦点进入画面。"));settings.add(Box.createVerticalGlue());settings.setPreferredSize(new Dimension(330,560));

        JPanel roster=new JPanel(new BorderLayout(0,10));roster.setOpaque(false);
        JPanel filters=new JPanel(new BorderLayout(8,0));filters.setOpaque(false);search.putClientProperty("JTextField.placeholderText","搜索队名或 ID");search.setToolTipText("搜索队名、学校或队伍 ID");filters.add(new JLabel("搜索名单"),BorderLayout.WEST);filters.add(search);onlyStars.setOpaque(false);filters.add(onlyStars,BorderLayout.EAST);roster.add(filters,BorderLayout.NORTH);
        teamTable.setRowSorter(sorter);configureTable(teamTable);teamTable.getColumnModel().getColumn(0).setMaxWidth(52);teamTable.getColumnModel().getColumn(1).setPreferredWidth(200);teamTable.getColumnModel().getColumn(5).setPreferredWidth(150);
        teamTable.setDefaultRenderer(Object.class,new DefaultTableCellRenderer(){public Component getTableCellRendererComponent(JTable t,Object v,boolean selected,boolean focus,int row,int col){super.getTableCellRendererComponent(t,v,selected,focus,row,col);if(!selected){int model=t.convertRowIndexToModel(row);setForeground(starred.contains(loaded.teams.get(model).id)?new Color(164,101,25):INK);}return this;}});
        configureTable(resultTable); resultTable.getColumnModel().getColumn(1).setPreferredWidth(260);
        resultTable.getColumnModel().getColumn(1).setCellRenderer(new DefaultTableCellRenderer(){public Component getTableCellRendererComponent(JTable t,Object v,boolean selected,boolean focus,int row,int col){super.getTableCellRendererComponent(t,v,selected,focus,row,col);String name=String.valueOf(v);if(name.startsWith("⭐ "))setText("<html><font face='Segoe UI Emoji' color='#E5A900'>⭐</font> "+name.substring(2).replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")+"</html>");return this;}});
        tabs.addTab("参赛名单 · 勾选打星",new JScrollPane(teamTable));tabs.addTab("最终排名 · 主持人核对",new JScrollPane(resultTable));roster.add(tabs);
        JPanel rosterFooter=new JPanel(new BorderLayout(0,7));rosterFooter.setOpaque(false);rosterFooter.add(counts,BorderLayout.NORTH);
        JPanel bulk=new JPanel(new FlowLayout(FlowLayout.LEFT,5,0));bulk.setOpaque(false);bulk.add(markButton);bulk.add(clearButton);rosterFooter.add(bulk,BorderLayout.CENTER);rosterFooter.add(hint("打星仍展示成绩，名次显示 *，不参与正式排名和奖牌。"),BorderLayout.SOUTH);roster.add(rosterFooter,BorderLayout.SOUTH);
        for(Component c:settings.getComponents())if(c instanceof JComponent)((JComponent)c).setAlignmentX(LEFT_ALIGNMENT);
        settings.setPreferredSize(new Dimension(310,790));
        JScrollPane settingsScroll=new JScrollPane(settings);settingsScroll.setBorder(BorderFactory.createEmptyBorder());settingsScroll.setPreferredSize(new Dimension(330,560));settingsScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);settingsScroll.getVerticalScrollBar().setUnitIncrement(24);
        JPanel center=new JPanel(new BorderLayout(18,0));center.setOpaque(false);center.add(settingsScroll,BorderLayout.WEST);center.add(roster);outer.add(center);
        JPanel bottom=new JPanel(new BorderLayout(0,9));bottom.setOpaque(false);notices.setEditable(false);notices.setLineWrap(true);notices.setWrapStyleWord(true);notices.setBackground(new Color(234,240,246));notices.setBorder(new EmptyBorder(7,10,7,10));notices.setText("导入后可核对最终名次；同一比赛的打星名单和奖牌设置会保存在本机。");bottom.add(new JScrollPane(notices),BorderLayout.NORTH);
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.RIGHT,8,0));actions.setOpaque(false);actions.add(saveButton);actions.add(exportButton);actions.add(previewButton);startButton.setBackground(ACCENT);startButton.setForeground(Color.WHITE);startButton.setFont(startButton.getFont().deriveFont(Font.BOLD,15));actions.add(startButton);bottom.add(actions,BorderLayout.CENTER);status.setForeground(new Color(75,95,116));bottom.add(status,BorderLayout.SOUTH);outer.add(bottom,BorderLayout.SOUTH);return outer;
    }
    private static JSpinner number(int value,int min,int max){return new JSpinner(new SpinnerNumberModel(value,min,max,1));}
    private static void applyFonts(Component c){Font old=c.getFont();if(old!=null)c.setFont(new Font("Microsoft YaHei",old.getStyle(),old.getSize()>=16?old.getSize():13));if(c instanceof Container)for(Component child:((Container)c).getComponents())applyFonts(child);}
    private static JLabel section(String text){JLabel l=new JLabel(text);l.setFont(l.getFont().deriveFont(Font.BOLD,16));l.setForeground(INK);l.setBorder(new EmptyBorder(0,0,8,0));l.setAlignmentX(LEFT_ALIGNMENT);return l;}
    private static JLabel hint(String text){JLabel l=new JLabel(text);l.setFont(l.getFont().deriveFont(12f));l.setForeground(new Color(96,111,129));l.setBorder(new EmptyBorder(3,0,3,0));l.setAlignmentX(LEFT_ALIGNMENT);return l;}
    private static JPanel medal(String text,JSpinner spinner,Color color){JPanel p=new JPanel(new BorderLayout(0,6));p.setOpaque(false);JLabel l=new JLabel(text);l.setForeground(color);l.setFont(l.getFont().deriveFont(Font.BOLD));p.add(l,BorderLayout.NORTH);p.add(spinner);return p;}
    private static JPanel field(String text,JComponent input){JPanel p=new JPanel(new BorderLayout(4,4));p.setOpaque(false);p.setBorder(new EmptyBorder(4,0,6,0));p.add(new JLabel(text),BorderLayout.NORTH);p.add(input);p.setAlignmentX(LEFT_ALIGNMENT);p.setMaximumSize(new Dimension(400,65));return p;}
    private static void configureTable(JTable t){t.setRowHeight(32);t.setShowGrid(false);t.setIntercellSpacing(new Dimension(0,1));t.setFillsViewportHeight(true);t.setSelectionBackground(new Color(220,237,239));t.setSelectionForeground(INK);t.getTableHeader().setReorderingAllowed(false);}
    private void bindActions(){
        importButton.addActionListener(e->{JFileChooser f=xmlChooser();if(f.showOpenDialog(this)==JFileChooser.APPROVE_OPTION)load(f.getSelectedFile().toPath());});
        reloadButton.addActionListener(e->{if(!source.getText().isBlank())load(Paths.get(source.getText()));});
        previewButton.addActionListener(e->prepare(false,null));startButton.addActionListener(e->prepare(true,null));
        exportButton.addActionListener(e->{JFileChooser f=new JFileChooser(root.toFile());f.setSelectedFile(new File("滚榜数据.ndjson"));if(f.showSaveDialog(this)==JFileChooser.APPROVE_OPTION){Path p=f.getSelectedFile().toPath();if(loaded!=null&&p.toAbsolutePath().normalize().equals(loaded.source.toAbsolutePath().normalize())){error(new IllegalArgumentException("导出位置不能覆盖原 XML。"));return;}if(Files.exists(p)&&JOptionPane.showConfirmDialog(this,"覆盖所选的导出文件？","导出",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;prepare(false,p);}});
        saveButton.addActionListener(e->{try{commitNumbers();saveProfile();status.setText("设置已保存；重新导入同一比赛会自动恢复。 ");}catch(Exception ex){error(ex);}});
        markButton.addActionListener(e->setSelectedStars(true));clearButton.addActionListener(e->setSelectedStars(false));
        search.getDocument().addDocumentListener(new DocumentListener(){public void insertUpdate(DocumentEvent e){filter();}public void removeUpdate(DocumentEvent e){filter();}public void changedUpdate(DocumentEvent e){filter();}});onlyStars.addActionListener(e->filter());
        ChangeListener changed=e->dirty();gold.addChangeListener(changed);silver.addChangeListener(changed);bronze.addChangeListener(changed);freeze.addChangeListener(changed);
        steps.addActionListener(e->updateStepInput());
        TransferHandler drop=new TransferHandler(){public boolean canImport(TransferSupport s){return !busy&&s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);}public boolean importData(TransferSupport s){try{List<?> files=(List<?>)s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);if(files.size()!=1)throw new IllegalArgumentException("请一次拖入一个 XML 文件。");load(((File)files.get(0)).toPath());return true;}catch(Exception ex){error(ex);return false;}}};source.setTransferHandler(drop);getRootPane().setTransferHandler(drop);
        getRootPane().registerKeyboardAction(e->{if(!busy)importButton.doClick();},KeyStroke.getKeyStroke(KeyEvent.VK_O,InputEvent.CTRL_DOWN_MASK),JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e->{if(saveButton.isEnabled())saveButton.doClick();},KeyStroke.getKeyStroke(KeyEvent.VK_S,InputEvent.CTRL_DOWN_MASK),JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e->{if(startButton.isEnabled())startButton.doClick();},KeyStroke.getKeyStroke(KeyEvent.VK_F5,0),JComponent.WHEN_IN_FOCUSED_WINDOW);
    }
    private JFileChooser xmlChooser(){JFileChooser f=new JFileChooser(loaded==null?root.toFile():loaded.source.getParent().toFile());f.setFileFilter(new FileNameExtensionFilter("PTA 比赛 XML","xml"));return f;}
    private void load(Path path){
        if(busy)return;saveQuietly();work("正在读取比赛和计算成绩…",()->ContestService.load(path),data->{
            loaded=data;source.setText(path.toAbsolutePath().toString());contestTitle.setText(data.title);contestTitle.setToolTipText(data.title);
            stats.setText(data.teams.size()+" 支队伍  /  "+data.submissionCount+" 次提交  /  比赛 "+data.durationMinutes+" 分钟  /  待判 "+data.pendingCount);
            restoring=true;starred.clear();for(var team:data.teams)if(team.starred)starred.add(team.id);gold.setValue(0);silver.setValue(0);bronze.setValue(0);freeze.setValue(data.freezeMinutes);steps.setSelectedIndex(StepOptions.ALL);stepTop.setValue(20);restoreProfile();restoring=false;
            search.setText("");onlyStars.setSelected(false);teamModel.fireTableDataChanged();resultModel.setRowCount(0);tabs.setSelectedIndex(0);filter();updateCounts();showNotices(data.warnings);
            status.setText("导入完成。设置奖牌和打星后，点击“核对名次与奖牌”或“开始滚榜”。");saveQuietly();
        });
    }
    private void commitNumbers() throws Exception {for(JSpinner s:List.of(gold,silver,bronze,freeze))s.commitEdit();if(steps.getSelectedIndex()==StepOptions.TOP)stepTop.setValue(StepOptions.parseTop(((JSpinner.NumberEditor)stepTop.getEditor()).getTextField().getText()));}
    private int value(JSpinner spinner){return ((Number)spinner.getValue()).intValue();}
    private void prepare(boolean launch,Path export){
        if(loaded==null||busy)return;if(launch&&resolver!=null&&resolver.isAlive()){JOptionPane.showMessageDialog(this,"滚榜窗口已在运行，请切换到该窗口；按 Ctrl + Q 退出后可重新开始。");return;}
        try{commitNumbers();saveProfile();}catch(Exception e){error(e);return;}
        final ContestService.Loaded data=loaded;final Set<String> stars=Set.copyOf(starred);final int g=value(gold),s=value(silver),b=value(bronze),f=value(freeze);
        Path output=export!=null?export:launch?home.resolve("sessions/"+DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").format(LocalDateTime.now())+"/events.ndjson"):home.resolve("work/preview.ndjson");
        work("正在生成正式排名和滚榜数据…",()->ContestService.prepare(data,stars,g,s,b,f,output),prepared->{
            resultModel.setRowCount(0);for(var row:prepared.rows)resultModel.addRow(new Object[]{row.rank,row.name,row.solved,row.penaltyMinutes,row.starred?"打星 · 不参评":row.award});showNotices(prepared.warnings);tabs.setSelectedIndex(1);
            status.setText("核对完成：金牌 "+prepared.goldCount+" / 银牌 "+prepared.silverCount+" / 铜牌 "+prepared.bronzeCount+"。 "+(export!=null?"已导出："+prepared.feed:""));
            if(launch)try{startResolver(prepared);}catch(Exception ex){error(ex);}
        });
    }
    private void startResolver(ContestService.Prepared prepared) throws IOException {
        Path feed=prepared.feed;
        Path log=feed.getParent().resolve("resolver.log");
        String cp=home.resolve("compatibility.jar")+File.pathSeparator+home.resolve("xcpc-launcher.jar")+File.pathSeparator+root.resolve("resolver-2.7.1470/lib")+File.separator+"*";
        List<String> cmd=new ArrayList<>(List.of(Paths.get(System.getProperty("java.home"),"bin","javaw.exe").toString(),"-Xmx4096m","-Dfile.encoding=UTF-8","-cp",cp,"org.icpc.tools.resolver.Resolver",feed.toAbsolutePath().toString(),"--display",String.valueOf(display.getSelectedIndex()+1)+(windowed.isSelected()?"e":""),"--speed",new String[]{"0.5","1","1.5","2","3"}[speed.getSelectedIndex()]));
        int stepRows=new StepOptions(steps.getSelectedIndex(),value(stepTop)).resolverRows(prepared.rows.stream().map(row->row.rank).toList());
        if(stepRows==0)throw new IllegalArgumentException("当前没有正式参赛队伍，请选择“全部逐步揭晓”或“按原版节奏推进”。");
        if(stepRows>0){cmd.add("--singleStep");cmd.add(String.valueOf(stepRows));}
        ProcessBuilder process=new ProcessBuilder(cmd).directory(root.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        applyResolverFont(process);
        resolver=process.start();
        Process current=resolver;long started=System.currentTimeMillis();startButton.setEnabled(false);status.setText("滚榜已启动。点击滚榜窗口后按空格推进，Ctrl + Q 退出。日志："+log);
        current.onExit().thenAccept(p->SwingUtilities.invokeLater(()->{if(resolver==current){resolver=null;startButton.setEnabled(!busy&&loaded!=null);if(p.exitValue()!=0||System.currentTimeMillis()-started<2500){error(new IOException("滚榜窗口未正常运行。请查看日志：\n"+log+"\n"+tail(log)));}else status.setText("滚榜窗口已关闭，可以调整设置后再次启动。");if(!isDisplayable())System.exit(0);}}));
    }
    private static void applyResolverFont(ProcessBuilder process) {
        // Respect an explicit user font and preserve bundled fonts that already render Chinese.
        if(process.environment().containsKey("ICPC_FONT"))return;
        Font font=org.icpc.tools.presentation.contest.internal.ICPCFont.getMasterFont();
        if(font==null||!font.canDisplay('中')||!font.canDisplay('文'))
            process.environment().put("ICPC_FONT","Microsoft YaHei");
    }
    private static String tail(Path p){try{List<String> lines=Files.readAllLines(p,StandardCharsets.UTF_8);return String.join("\n",lines.subList(Math.max(0,lines.size()-8),lines.size()));}catch(Exception e){return "";}}
    private <T> void work(String message,Callable<T> task,Consumer<T> success){busy=true;setReady(false);status.setText(message);setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));new SwingWorker<T,Void>(){protected T doInBackground()throws Exception{return task.call();}protected void done(){busy=false;setCursor(Cursor.getDefaultCursor());try{success.accept(get());}catch(Exception e){Throwable t=e;while(t.getCause()!=null)t=t.getCause();error(t);}finally{setReady(loaded!=null);}}}.execute();}
    private void setReady(boolean ready){importButton.setEnabled(!busy);reloadButton.setEnabled(!busy&&!source.getText().isBlank());for(JComponent c:List.of(previewButton,exportButton,saveButton,markButton,clearButton,teamTable,gold,silver,bronze,freeze,speed,steps,display,windowed))c.setEnabled(ready&&!busy);updateStepInput();startButton.setEnabled(ready&&!busy&&(resolver==null||!resolver.isAlive()));}
    private void updateStepInput(){stepTop.setEnabled(loaded!=null&&!busy&&steps.getSelectedIndex()==StepOptions.TOP);}
    private void filter(){String q=search.getText().strip().toLowerCase(Locale.ROOT);sorter.setRowFilter(new RowFilter<>(){public boolean include(Entry<? extends TeamModel,? extends Integer> entry){if(loaded==null)return false;var t=loaded.teams.get(entry.getIdentifier());return (!onlyStars.isSelected()||starred.contains(t.id))&&(t.name+" "+t.organization+" "+t.id).toLowerCase(Locale.ROOT).contains(q);}});updateCounts();}
    private void setSelectedStars(boolean star){int[] selected=teamTable.getSelectedRows();List<String> ids=new ArrayList<>();for(int i:selected)ids.add(loaded.teams.get(teamTable.convertRowIndexToModel(i)).id);for(String id:ids){if(star)starred.add(id);else starred.remove(id);}teamModel.fireTableDataChanged();filter();dirty();updateCounts();}
    private void dirty(){if(restoring||loaded==null)return;resultModel.setRowCount(0);status.setText("设置已变化，请重新核对；开始滚榜会自动使用最新设置。");updateCounts();}
    private void updateCounts(){if(loaded!=null)counts.setText("正式参赛 "+(loaded.teams.size()-starred.size())+" 支  ·  打星 "+starred.size()+" 支  ·  当前显示 "+teamTable.getRowCount()+" 支");}
    private void showNotices(List<String> warnings){notices.setText(warnings.isEmpty()?"数据检查通过。源 XML 保持不变；滚榜文件包含正式排名与本次奖牌配置。":String.join("\n",warnings));notices.setCaretPosition(0);}
    private Path profilePath()throws Exception{String id=loaded.contestId==null||loaded.contestId.isBlank()?loaded.title:loaded.contestId;return home.resolve("profiles/"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8))).substring(0,20)+".properties");}
    private void saveProfile() throws Exception {
        if(loaded==null)return;Properties p=new Properties();p.setProperty("contest",loaded.title);p.setProperty("gold",gold.getValue().toString());p.setProperty("silver",silver.getValue().toString());p.setProperty("bronze",bronze.getValue().toString());p.setProperty("freeze",freeze.getValue().toString());p.setProperty("starred",String.join(",",new TreeSet<>(starred)));p.setProperty("speed",String.valueOf(speed.getSelectedIndex()));new StepOptions(steps.getSelectedIndex(),value(stepTop)).save(p);p.setProperty("display",String.valueOf(display.getSelectedIndex()));p.setProperty("windowed",String.valueOf(windowed.isSelected()));writeProperties(profilePath(),p);
        Properties last=new Properties();last.setProperty("source",loaded.source.toAbsolutePath().toString());writeProperties(home.resolve("last.properties"),last);
    }
    private static void writeProperties(Path path,Properties p)throws IOException{Files.createDirectories(path.getParent());Path tmp=path.resolveSibling(path.getFileName()+".tmp");try(Writer w=Files.newBufferedWriter(tmp,StandardCharsets.UTF_8)){p.store(w,"XCPC Resolver Assistant");}try{Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}}
    private static Properties readProperties(Path path)throws IOException{Properties p=new Properties();if(Files.exists(path))try(Reader r=Files.newBufferedReader(path,StandardCharsets.UTF_8)){p.load(r);}return p;}
    private void restoreProfile(){try{Properties p=readProperties(profilePath());if(p.isEmpty())return;gold.setValue(setting(p,"gold",0,0,10000));silver.setValue(setting(p,"silver",0,0,10000));bronze.setValue(setting(p,"bronze",0,0,10000));freeze.setValue(setting(p,"freeze",loaded.freezeMinutes,0,loaded.durationMinutes));Set<String> known=new HashSet<>();for(var t:loaded.teams)known.add(t.id);if(p.containsKey("starred")){starred.clear();for(String id:p.getProperty("starred","").split(","))if(known.contains(id))starred.add(id);}speed.setSelectedIndex(setting(p,"speed",1,0,4));StepOptions savedSteps=StepOptions.restore(p);steps.setSelectedIndex(savedSteps.mode());stepTop.setValue(savedSteps.topRanks());display.setSelectedIndex(setting(p,"display",0,0,display.getItemCount()-1));windowed.setSelected(Boolean.parseBoolean(p.getProperty("windowed","true")));}catch(Exception e){e.printStackTrace();notices.setText("上次设置未能恢复，请重新设置："+e.getMessage());}}
    private static int setting(Properties p,String name,int fallback,int min,int max){try{return Math.max(min,Math.min(max,Integer.parseInt(p.getProperty(name))));}catch(Exception e){return fallback;}}
    private void saveQuietly(){try{if(loaded!=null){commitNumbers();saveProfile();}}catch(Exception e){e.printStackTrace();}}
    private void restoreLastSource(){try{String last=readProperties(home.resolve("last.properties")).getProperty("source","");if(!last.isBlank()&&Files.isRegularFile(Paths.get(last)))load(Paths.get(last));}catch(Exception e){e.printStackTrace();}}
    private void error(Throwable e){e.printStackTrace();status.setText("未完成："+e.getMessage());JTextArea text=new JTextArea(e.getMessage()==null?e.toString():e.getMessage(),8,65);text.setLineWrap(true);text.setWrapStyleWord(true);text.setEditable(false);JOptionPane.showMessageDialog(this,new JScrollPane(text),"请检查",JOptionPane.ERROR_MESSAGE);}
    private void showHelp(){JOptionPane.showMessageDialog(this,"1. 选择比赛结束后导出的 PTA XML。\n2. 输入金、银、铜牌各自的数量，勾选打星选手。\n3. 核对最终名次与奖牌，再开始滚榜。\n\n快捷键作用于当前获得焦点的滚榜窗口：\n空格 / F / PageDown：下一步；B / R / PageUp：上一步\n2 / 1：无延迟前进 / 后退；0：回到开始\n+ / = / ↑：加速；- / ↓：减速；J：恢复原速度\nI：切换提交信息；P：暂停 / 恢复榜单自动滚动\nCtrl + Q：退出滚榜\n\n助手窗口：Ctrl + O 导入，Ctrl + S 保存，F5 开始。\n全屏请先取消“窗口彩排”；多屏投影可选择播放屏幕。\n\n打星参与成绩展示，不占正式名次和奖牌。\n奖牌按数量分配；如同分跨奖牌线，请按赛事规则核对提示。\n配置保存在 launcher/profiles，播放记录在 launcher/sessions。\n所有操作均在本机完成；原 XML 和原 Resolver 文件不会被覆盖。","使用帮助",JOptionPane.INFORMATION_MESSAGE);}
    private final class TeamModel extends AbstractTableModel {
        private final String[] columns={"打星","队伍 / 选手","学校","解题","罚时（分）","队伍 ID"};
        public int getRowCount(){return loaded==null?0:loaded.teams.size();}public int getColumnCount(){return columns.length;}public String getColumnName(int c){return columns[c];}public Class<?> getColumnClass(int c){return c==0?Boolean.class:c==3?Integer.class:c==4?Long.class:String.class;}public boolean isCellEditable(int r,int c){return c==0&&!busy;}
        public Object getValueAt(int r,int c){var t=loaded.teams.get(r);return switch(c){case 0->starred.contains(t.id);case 1->t.name;case 2->t.organization;case 3->t.solved;case 4->t.penaltyMinutes;default->t.id;};}
        public void setValueAt(Object v,int r,int c){String id=loaded.teams.get(r).id;if(Boolean.TRUE.equals(v))starred.add(id);else starred.remove(id);fireTableRowsUpdated(r,r);filter();dirty();updateCounts();}
    }
}

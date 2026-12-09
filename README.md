# SDUWH XCPC 滚榜助手

面向 PTA 导出文件的 Windows 中文滚榜入口，基于 **ICPC Resolver 2.7.1470**。导入比赛 XML、设置金银铜牌数量、勾选打星队伍、配置开场校徽与学校名称后，即可启动滚榜画面。

滚榜榜单布局、配色、揭晓动画和颁奖画面沿用原版；开场画面保留比赛标题与 `icpc.foundation` 主视觉，支持在底部展示自定义学校校徽与学校名称。

## 下载与运行

1. 安装 **64 位 Java 17 或更新版本**。例如从 [Eclipse Temurin 官网](https://adoptium.net/temurin/releases/)选择 Windows、x64、Java 17 或更新版本。
2. 在 [Releases](https://github.com/xlqs23/SDUWH-XCPC-RankingScroll/releases) 下载 `SDUWH-XCPC-RankingScroll-v版本号-windows-x64.zip`。日常使用请选择该便携包。
3. 将 ZIP **完整解压**到有写入权限的文件夹，保留文件夹结构。
4. 双击 **`XCPC滚榜助手.exe`**。不需要运行 BAT，也不需要输入命令。

便携包不内置 Java。首次试用可以导入包内的 [`examples/demo-contest.xml`](examples/demo-contest.xml)，其中不含真实参赛者信息。

## 比赛结束后的操作

1. 从 PTA 导出最终比赛 XML，确认所有提交已判完。
2. 点击“选择 XML”，或将 XML 直接拖入窗口（也支持拖到 EXE 图标上打开）。
3. 输入金、银、铜牌**各自的数量**（例如 `3 / 5 / 8` 表示 3 金、5 银、8 铜；`0` 表示不颁发该类奖牌）。
4. 在“参赛名单”中勾选打星队伍。支持按队名、学校或队伍 ID 搜索，以及多选后点击“选中打星 / 取消打星”。
5. 可选：在左侧“开场学校标识”中填写**学校名称**并选择**学校校徽**（支持 `.png`、`.svg`、`.jpg` 等格式，可直接拖入图片预览）。
6. 点击“核对排名”，在“最终排名”页检查正式名次、打星名单与奖牌归属。
7. 选择推进方式和播放速度。彩排时保留“窗口模式”；投影时取消勾选并选择输出屏幕。
8. 点击“开始滚榜”（或按 `F5`），点击滚榜窗口获取焦点后用空格推进。

同一比赛的奖牌、打星、播放设置以及开场学校标识会自动保存在本机。

## 打星与奖牌规则

- 打星队伍保留成绩和滚榜动画，队名前显示 `⭐`，名次显示 `*`。
- 打星不占正式名次，不分配金银铜牌。仅在队名里写星号不会自动改变参评资格，请以勾选状态为准。
- 奖牌按正式队伍的最终排序和输入数量分配。数量超过正式队伍总数时会阻止启动。
- 成绩与排序复用 Resolver 的计算规则，包括罚时和最后通过时间。完全并列跨奖牌线时会提示；当前仍按输入数量分配，请根据赛事规则调整后再核对。
- 奖牌覆盖零通过队伍时会提示。未判完的数据不能直接启动正式滚榜。
- 助手只生成设置的金银铜牌，不附加原版默认的一血奖或组别冠军奖。

导出的滚榜文件应通过本助手启动，以加载打星兼容层。直接使用原版 BAT 读取导出文件，无法保证打星后的正式名次显示正确。

## 自定义逐步揭晓范围

提供三种推进方式：

| 方式 | 行为 |
| --- | --- |
| 全部逐步揭晓 | 全榜按主持人的按键逐步推进，适合彩排与精细控制 |
| 前 N 名逐步揭晓 | 右侧输入 `1–10000` 的整数；进入最终正式前 N 名的范围后逐步揭晓 |
| 原版自动节奏 | 使用 Resolver 原有的停顿与推进逻辑 |

前 N 名按**最终正式名次**计算，打星不占名额，边界上的并列正式队伍一起包含。为保持原版榜单的顺序，处于该范围内的打星行仍会正常播放。全员打星时请选择“全部逐步揭晓”或“按原版节奏推进”。

## 快捷键

以下按键作用于**获得焦点的滚榜窗口**：

| 按键 | 功能 |
| --- | --- |
| 空格 / F / PageDown | 前进一步 |
| B / R / PageUp | 后退一步 |
| 2 / 1 | 无延迟前进 / 后退一步 |
| 0 | 回到开头 |
| ↑ / + / = | 加速 |
| ↓ / - | 减速 |
| J | 恢复原速度 |
| I | 显示 / 隐藏提交信息 |
| P | 暂停 / 恢复榜单自动滚动；不会中断当前揭晓动画 |
| Ctrl + Q | 退出滚榜，返回助手 |

助手窗口支持 `Ctrl + O` 导入、`Ctrl + S` 保存设置、`F5` 开始。上述播放按键按 2.7.1470 的实现核对；`+/-` 方向以本表为准。

## 常见问题

**双击提示找不到 Java。** 安装 64 位 Java 17+。助手会查找常见安装位置、`JAVA_HOME` 和可用的 PATH 路径；如使用自定义位置，可将 `JAVA_HOME` 设置为 Java 安装目录。

**文件导入后提示未判完。** 等 PTA 上所有提交得到最终判定后重新导出。不要把缺失判定当成错误答案手动补入。

**按空格没有反应。** 先点击滚榜画面，让焦点从助手窗口切换到 Resolver。动画推进需要时间，也可以使用 `2` 快进一步。

**设置了封榜却没有待揭晓提交。** 检查“结束前封榜（分钟）”是否符合比赛设置，并确认该时间段内确有提交。封榜时长是距比赛结束的时长，例如五小时比赛最后一小时封榜填写 `60`。

**如何全屏投影？** 取消勾选“窗口模式”，选择对应输出屏幕，再点击“开始滚榜”。

**零奖牌会自动变成 4 金 4 银 4 铜吗？** 不会。助手保留“零奖牌”的明确设置。

**重复双击 EXE 会启动多份吗？** 同一目录的助手已打开时，会提示切换到现有窗口。

**启动失败如何定位？** 查看 `launcher/logs/` 中的助手日志，以及对应 `launcher/sessions/` 子目录中的 `resolver.log`。提交 Issue 前请删除日志里的参赛信息和个人路径。

## 文件、隐私与备份

| 路径 | 内容 |
| --- | --- |
| `XCPC滚榜助手.exe` | Windows 双击入口 |
| `launcher/xcpc-launcher.jar` | 中文助手及成绩处理 |
| `launcher/compatibility.jar` | 打星名次显示兼容层 |
| `resolver-2.7.1470/` | 原版 Resolver 发行文件 |
| `examples/demo-contest.xml` | 公开演示比赛 |
| `launcher/profiles/` | 本机各场比赛的设置 |
| `launcher/sessions/` | 本机生成的滚榜数据和播放日志 |
| `launcher/logs/` | 本机启动和运行日志 |

助手在本机读取和处理 XML，不需要上传参赛名单或连接比赛服务器；原 XML 与原版 Resolver JAR 不会被覆盖。导出文件、配置和日志可能包含姓名、队伍 ID、成绩或本机路径，请按比赛资料管理。公开仓库和便携发布包仅包含演示数据，不包含真实比赛名单、个人配置、日志或截图。

移动到另一台电脑时复制完整便携目录，并在该电脑安装 Java。备份个人比赛配置时可另外保留 `launcher/profiles/`；对外分发请使用下面的白名单打包脚本。

## 从源码构建

需要 Windows、**JDK 17+**（包含 `javac` 和 `jar`）及 Windows .NET Framework C# 编译器。源码仓库不提交原版 Resolver 依赖和生成的二进制文件；便携发布包已包含这些运行文件。

1. 克隆或下载本源码仓库，并打开仓库根目录。
2. 从 ICPC Tools 的 [v2.7.1470 官方发布页](https://github.com/icpctools/icpctools/releases/tag/v2.7.1470) 下载 [`resolver-2.7.1470.zip`](https://github.com/icpctools/icpctools/releases/download/v2.7.1470/resolver-2.7.1470.zip)，将 ZIP 放在仓库根目录。请使用这一固定版本，兼容包不适用于任意新版。
3. 解压前核验 ZIP 的 SHA-256：

```powershell
$expected = '94ddaf7fcc274533356c65c9a78cc3d6f91a927a35b3ba17b4de66b246563681'
$actual = (Get-FileHash -LiteralPath .\resolver-2.7.1470.zip -Algorithm SHA256).Hash.ToLowerInvariant()
if ($actual -ne $expected) { throw 'Resolver ZIP 校验失败，请重新下载官方文件。' }
```

4. 解压 ZIP，将原版文件放进仓库根目录下的 `resolver-2.7.1470` 文件夹。检查目录层级，避免重复嵌套；下面这些路径必须存在：

```text
仓库根目录/
  launcher/
  examples/
  resolver-2.7.1470/
    LICENSE
    resolver.bat
    lib/
      contestModel.jar
      resolver.jar
      presentations.jar
      ...其余原版依赖
```

5. 关闭助手和滚榜窗口，在仓库根目录执行构建与公开演示数据回归检查：

```powershell
powershell -ExecutionPolicy Bypass -File .\launcher\build.ps1 -Test
```

若 JDK 安装在自定义位置，使用 `-JavaHome "你的JDK安装目录"`。构建会重新生成主 JAR、打星显示兼容 JAR 和根目录 EXE。兼容包针对 **Resolver 2.7.1470**，升级原版时需要重新检查适配。

源码位于 `launcher/src/`，原生入口位于 `launcher/native/`，显示兼容包生成工具位于 `launcher/tools/`。回归检查位于 `launcher/test/`，`-Test` 默认使用仓库中的匿名 `examples/demo-contest.xml`，不需要个人比赛文件。仅编译测试而不替换现有程序时，可加 `-StageOnly`。

打包便携版本：

```powershell
powershell -ExecutionPolicy Bypass -File .\launcher\package-release.ps1 -Version 2.0.0
```

输出位于 `dist/`，同时生成 SHA-256 校验文件。脚本使用明确文件白名单，缺少必需文件时停止，不会打包本机比赛记录。已存在同名发布包时，可在确认后加 `-Force` 重新生成。

## 来源与许可

基于 [ICPC Tools Resolver](https://tools.icpc.global/resolver)。本项目保留原版播放器，通过独立配置界面和兼容层支持 PTA 滚榜工作流。

许可见本仓库的 [LICENSE](LICENSE) 与 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。下载的原版 Resolver 发行包及本项目便携包另保留 `resolver-2.7.1470/LICENSE`。ICPC Software License 包含非商业使用、保留版权说明和公开源码等条件。

更详细的操作说明见 [滚榜助手使用说明](滚榜助手使用说明.md)。

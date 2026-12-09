# Third-party notices

## ICPC Tools / Resolver

SDUWH-XCPC-RankingScroll is a launcher and compatibility layer for **ICPC Tools Resolver 2.7.1470**. The original scoreboard, animation and award presentation are supplied by ICPC Tools.

- Copyright (C) 2019 ICPC Foundation.
- Upstream project and source: <https://github.com/icpctools/icpctools>.
- Matching release and source tag: <https://github.com/icpctools/icpctools/releases/tag/v2.7.1470>.
- Original license: **ICPC Software License**, reproduced in the project's `LICENSE` file and present in the original Resolver distribution as `resolver-2.7.1470/LICENSE`.
- Upstream license text: <https://github.com/icpctools/icpctools/blob/main/LICENSE>.

The ICPC Software License is **not the MIT License**. Its conditions include a restriction on commercial or income-generating use without an express written exception from the ICPC Foundation, retention of the copyright and permission notice, public availability of source code, inclusion of the license in distributed versions, and the Foundation's stated right of written revocation. The complete license text governs; this paragraph does not replace it.

The compatibility work includes:

- `launcher/src/org/icpc/tools/contest/model/internal/Ranking.java`: an adaptation of the ICPC ranking implementation that omits unofficial teams from official rank numbering.
- `launcher/src/org/icpc/tools/presentation/contest/internal/presentations/resolver/SplashPresentation.java`: an adaptation of the Resolver opening splash presentation that preserves the contest title, pending count and ICPC Foundation centerpiece while displaying an optional hosting school emblem and name in the bottom area.
- `launcher/tools/PatchPresentation.java`: a reproducible build-time patch of two upstream presentation classes and the Resolver argument parser. It changes rank text for unofficial teams and accepts a first-row single-step threshold. The generated `compatibility.jar` contains modified upstream classes.

The upstream license and attribution must accompany these adapted components and their binary distributions. This project does not relicense the upstream implementation or third-party dependencies as MIT.

## Dependencies in the original Resolver distribution

The source repository contains the launcher and compatibility sources. The portable release uses Resolver 2.7.1470 obtained from its [official release](https://github.com/icpctools/icpctools/releases/tag/v2.7.1470), with the original dependency JARs and their notices retained. Do not strip `META-INF/LICENSE*`, `META-INF/NOTICE*`, `META-INF/licenses/`, `about.html`, or `about_files/` when preparing a distribution.

The following declarations were inspected in the local 2.7.1470 dependency files. This inventory is not an alternative license for those components.

| Component | Declaration and notice location |
| --- | --- |
| JNA / JNA Platform 5.19.1 | `META-INF/LICENSE`: Apache-2.0 **or** LGPL-2.1-or-later, at the recipient's choice. |
| JSVG 2.1.0 | `META-INF/LICENSE`: MIT; copyright 2021–2024 Jannis Weis. |
| Eclipse Tyrus 2.2.2 | `META-INF/LICENSE.md`, `META-INF/LICENSE.txt`, and `META-INF/NOTICE.md`; notice declares EPL-2.0 or GPL-2.0 with Classpath exception under the stated conditions, and lists additional third-party content. |
| Eclipse SWT platform JARs | `about.html` declares EPL-2.0 and identifies third-party material. Retain `about_files/`, including JPEG notices and the Windows WebView2 license where present. |
| SnakeYAML 2.6 | The manifest and embedded Maven POM declare Apache License 2.0. |
| Nayuki QR Code generator 1.8.0 | Embedded Maven POM declares the MIT License. |
| VLCJ 4.12.1 and VLCJ Natives 4.12.0 | Embedded Maven POMs declare GPL v3. These dependencies must not be described as being covered solely by the ICPC license. |
| Sentry OpenTelemetry agent 8.12.0 | Contains a detailed dependency report at `META-INF/licenses/licenses.md`, individual notices below that directory, and additional license/notice files under `inst/META-INF/`. Retain the complete notice set. |

If distributing these dependencies separately or in a new binary bundle, include their applicable license texts, notices and corresponding source information as required by the respective licenses. The original embedded Maven POMs or manifest declarations alone are not a substitute for missing full license texts or source obligations.

## Emoji and fonts

The original presentation library includes Twemoji graphics under `font/twemoji/`. The star marker uses the library's existing `font/twemoji/2b50.svg` renderer; this project does not modify that graphic. Twemoji graphics are by Twitter and other contributors under [Creative Commons Attribution 4.0 International](https://github.com/twitter/twemoji/blob/master/LICENSE-GRAPHICS). Project: <https://github.com/twitter/twemoji>.

When `ICPC_FONT` is not explicitly set and the active bundled font cannot render Chinese, the launcher sets `ICPC_FONT=Microsoft YaHei` only for the Resolver child process. A bundled font that already supports Chinese and an explicit user font selection are preserved. The helper does not replace the official bundled font or redistribute Windows or user-installed font files. The star marker continues to use the official presentation library's bundled Twemoji graphic.

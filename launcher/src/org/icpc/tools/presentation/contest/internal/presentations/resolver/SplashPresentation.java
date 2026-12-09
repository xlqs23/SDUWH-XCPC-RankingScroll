package org.icpc.tools.presentation.contest.internal.presentations.resolver;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.icpc.tools.contest.Trace;
import org.icpc.tools.contest.model.IContest;
import org.icpc.tools.contest.model.ISubmission;
import org.icpc.tools.presentation.contest.internal.AbstractICPCPresentation;
import org.icpc.tools.presentation.contest.internal.ICPCFont;
import org.icpc.tools.presentation.contest.internal.ImageScaler;
import org.icpc.tools.presentation.contest.internal.NLS;
import org.icpc.tools.presentation.contest.internal.nls.Messages;
import xcpc.SchoolBranding;

/**
 * Custom Resolver opening splash screen:
 * Preserves contest title, pending count, and ICPC Foundation centerpiece while
 * replacing bottom credits with optional hosting school emblem and school name.
 */
public class SplashPresentation extends AbstractICPCPresentation {
    protected Font titleFont;
    protected Font attrFont;
    protected Font smallFont;

    private Font schoolBaseFont;
    private BufferedImage rawCenterImage;
    private BufferedImage fittedCenterImage;
    private int fittedMaxW = -1;
    private int fittedMaxH = -1;

    private String schoolName = "";
    private BufferedImage schoolLogo;

    public SplashPresentation() {
        super();
    }

    @Override
    public void init() {
        float dpi = 96.0f;
        float inch = height * 72.0f / dpi / 10.0f;
        titleFont = ICPCFont.deriveFont(Font.BOLD, inch * 1.25f);
        attrFont = ICPCFont.deriveFont(Font.PLAIN, inch * 0.3f);
        smallFont = ICPCFont.deriveFont(Font.BOLD, inch * 0.225f);
        schoolBaseFont = ICPCFont.deriveFont(Font.BOLD, Math.max(14.0f, inch * 0.46f));

        fittedCenterImage = null;
        fittedMaxW = -1;
        fittedMaxH = -1;

        IContest contest = getContest();
        BufferedImage contestLogo = null;
        if (contest != null && width > 0 && height > 0) {
            contestLogo = contest.getLogoImage((int) (width * 0.8), (int) (height * 0.5), getModeTag(), true, true);
        }
        rawCenterImage = contestLogo != null ? contestLogo : loadIdResource();

        schoolName = SchoolBranding.configuredName();
        schoolLogo = null;
        Path logoPath = SchoolBranding.configuredLogoPath();
        if (logoPath != null && width > 0 && height > 0) {
            int maxLogoW = Math.max(48, (int) Math.round(width * 0.22));
            int maxLogoH = Math.max(36, (int) Math.round(height * 0.115));
            try {
                schoolLogo = SchoolBranding.loadLogo(logoPath, maxLogoW, maxLogoH);
            } catch (Exception e) {
                Trace.trace(Trace.WARNING, "Could not load configured school emblem: " + logoPath, e);
            }
        }
    }

    private BufferedImage loadIdResource() {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream("images/id.png")) {
            if (in == null) return null;
            return ImageIO.read(in);
        } catch (Exception e) {
            return null;
        }
    }

    private BufferedImage getCenterImage(int maxW, int maxH) {
        if (rawCenterImage == null || maxW <= 0 || maxH <= 0) return null;
        if (fittedCenterImage != null && fittedMaxW == maxW && fittedMaxH == maxH) {
            return fittedCenterImage;
        }
        fittedMaxW = maxW;
        fittedMaxH = maxH;
        fittedCenterImage = ImageScaler.scaleImage(rawCenterImage, (double) maxW, (double) maxH);
        return fittedCenterImage;
    }

    @Override
    public long getDelayTimeMs() {
        return 30000L;
    }

    @Override
    public void paint(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);

        int border = Math.max(16, height / 20);
        g.setColor(Color.WHITE);
        g.setFont(titleFont);
        FontMetrics titleFm = g.getFontMetrics();

        String contestTitle = "Could not load contest!";
        IContest contest = getContest();
        if (contest != null && contest.getName() != null) {
            contestTitle = contest.getName();
        }

        int y = border;
        String[] titleLines = splitString(g, contestTitle, Math.max(100, width - border * 2));
        for (String line : titleLines) {
            g.drawString(line, (width - titleFm.stringWidth(line)) / 2, y + titleFm.getAscent());
            y += titleFm.getHeight();
        }

        g.setFont(smallFont);
        FontMetrics smallFm = g.getFontMetrics();
        if (contest != null) {
            int pendingCount = 0;
            for (ISubmission submission : contest.getSubmissions()) {
                if (!contest.isJudged(submission)) pendingCount++;
            }
            String pendingText = NLS.bind(Messages.splashPending, Integer.toString(pendingCount));
            g.drawString(pendingText, (width - smallFm.stringWidth(pendingText)) / 2, y + smallFm.getHeight());
        }
        int topSectionBottom = y + smallFm.getHeight() + smallFm.getDescent();

        boolean hasLogo = schoolLogo != null;
        boolean hasName = schoolName != null && !schoolName.isEmpty();
        boolean hasSchoolSection = hasLogo || hasName;

        int bottomSectionTop = height - border;
        Font activeSchoolFont = null;
        FontMetrics schoolFm = null;
        int logoW = hasLogo ? schoolLogo.getWidth() : 0;
        int logoH = hasLogo ? schoolLogo.getHeight() : 0;
        int gap = (hasLogo && hasName) ? Math.max(14, (int) Math.round(height * 0.024)) : 0;
        int textW = 0;
        int blockH = 0;
        int totalW = 0;

        if (hasSchoolSection) {
            if (hasName) {
                activeSchoolFont = resolveSchoolFont(schoolBaseFont, schoolName);
                int maxAllowedTextW = Math.max(120, width - border * 3 - logoW - gap);
                g.setFont(activeSchoolFont);
                schoolFm = g.getFontMetrics();
                textW = schoolFm.stringWidth(schoolName);
                if (textW > maxAllowedTextW && textW > 0) {
                    float scaledSize = Math.max(14.0f, activeSchoolFont.getSize2D() * maxAllowedTextW / textW);
                    activeSchoolFont = activeSchoolFont.deriveFont(scaledSize);
                    g.setFont(activeSchoolFont);
                    schoolFm = g.getFontMetrics();
                    textW = schoolFm.stringWidth(schoolName);
                }
            }
            int textH = schoolFm != null ? schoolFm.getHeight() : 0;
            blockH = Math.max(logoH, textH);
            totalW = logoW + gap + textW;
            int dividerSpace = Math.max(14, (int) Math.round(height * 0.025));
            bottomSectionTop = height - border - blockH - dividerSpace;
        }

        int verticalPad = Math.max(12, (int) Math.round(height * 0.028));
        int availableCenterW = Math.max(80, (int) Math.round(width * 0.8));
        int availableCenterH = Math.min(
            Math.max(60, (int) Math.round(height * 0.5)),
            Math.max(60, bottomSectionTop - topSectionBottom - verticalPad * 2));
        BufferedImage centerImg = getCenterImage(availableCenterW, availableCenterH);
        if (centerImg != null) {
            int centerZoneMidY = topSectionBottom + (bottomSectionTop - topSectionBottom) / 2;
            int imgX = (width - centerImg.getWidth()) / 2;
            int imgY = Math.max(topSectionBottom + 4, centerZoneMidY - centerImg.getHeight() / 2);
            g.drawImage(centerImg, imgX, imgY, null);
        }

        if (hasSchoolSection) {
            int blockCenterY = height - border - blockH / 2;
            int dividerY = bottomSectionTop + Math.max(4, (height - border - blockH - bottomSectionTop) / 3);
            int dividerHalfW = Math.min(width / 4, Math.max(90, totalW / 2 + 28));
            int midX = width / 2;

            Paint oldPaint = g.getPaint();
            Color edge = new Color(255, 255, 255, 0);
            Color centerLine = new Color(255, 255, 255, 55);
            g.setStroke(new BasicStroke(1.2f));
            g.setPaint(new GradientPaint(midX - dividerHalfW, dividerY, edge, midX, dividerY, centerLine));
            g.drawLine(midX - dividerHalfW, dividerY, midX, dividerY);
            g.setPaint(new GradientPaint(midX, dividerY, centerLine, midX + dividerHalfW, dividerY, edge));
            g.drawLine(midX, dividerY, midX + dividerHalfW, dividerY);
            g.setPaint(oldPaint);

            int startX = (width - totalW) / 2;
            if (hasLogo) {
                g.drawImage(schoolLogo, startX, blockCenterY - logoH / 2, null);
            }
            if (hasName && activeSchoolFont != null && schoolFm != null) {
                g.setColor(new Color(244, 247, 252));
                g.setFont(activeSchoolFont);
                int textX = startX + logoW + gap;
                int baselineY = blockCenterY + (schoolFm.getAscent() - schoolFm.getDescent()) / 2;
                g.drawString(schoolName, textX, baselineY);
            }
        }

        g.setColor(Color.DARK_GRAY);
        g.setFont(smallFont);
        FontMetrics versionFm = g.getFontMetrics();
        String version = Trace.getVersion();
        if (version != null) {
            g.drawString(version, width - border - versionFm.stringWidth(version), height - border / 2);
        }
    }

    private static Font resolveSchoolFont(Font preferred, String text) {
        if (preferred != null && preferred.canDisplayUpTo(text) == -1) {
            return preferred;
        }
        float size = preferred != null ? preferred.getSize2D() : 32.0f;
        Font fallback = new Font("Microsoft YaHei UI", Font.BOLD, Math.round(size)).deriveFont(Font.BOLD, size);
        if (fallback.canDisplayUpTo(text) == -1) return fallback;
        return new Font(Font.SANS_SERIF, Font.BOLD, Math.round(size)).deriveFont(Font.BOLD, size);
    }
}

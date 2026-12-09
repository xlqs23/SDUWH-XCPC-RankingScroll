package xcpc;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import javax.imageio.ImageIO;
import org.icpc.tools.contest.model.feed.DiskContestSource;
import org.icpc.tools.contest.model.internal.Contest;
import org.icpc.tools.presentation.contest.internal.presentations.resolver.SplashPresentation;

/** Headless verification for school branding configuration, SVG/PNG loading, and SplashPresentation layout. */
public final class SplashBrandingTest {
    private static int checks;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    private static int countNonBlackPixels(BufferedImage img, int x0, int y0, int x1, int y1) {
        int count = 0;
        for (int y = Math.max(0, y0); y < Math.min(img.getHeight(), y1); y += 2) {
            for (int x = Math.max(0, x0); x < Math.min(img.getWidth(), x1); x += 2) {
                int rgb = img.getRGB(x, y) & 0xFFFFFF;
                int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
                if (r > 24 || g > 24 || b > 24) count++;
            }
        }
        return count;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: SplashBrandingTest <demo XML> <staged output directory>");
        }
        Path demoXml = Path.of(args[0]).toAbsolutePath().normalize();
        Path stageOut = Path.of(args[1]).toAbsolutePath().normalize();
        Files.createDirectories(stageOut);

        // 1. Create synthetic SVG and PNG emblems
        Path svgLogo = stageOut.resolve("school-badge.svg");
        String svg = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 120 120'>"
            + "<circle cx='60' cy='60' r='56' fill='#9B0D14' stroke='#F8FAFC' stroke-width='5'/>"
            + "<circle cx='60' cy='60' r='42' fill='none' stroke='#FDE68A' stroke-width='2.5'/>"
            + "<path d='M38 74 L60 34 L82 74 Z' fill='#FFFFFF'/>"
            + "<circle cx='60' cy='68' r='8' fill='#9B0D14'/>"
            + "</svg>";
        Files.writeString(svgLogo, svg, StandardCharsets.UTF_8);

        BufferedImage loadedSvg = SchoolBranding.loadLogo(svgLogo, 240, 100);
        check(loadedSvg.getWidth() == 100 && loadedSvg.getHeight() == 100,
            "1:1 SVG preserves tight aspect ratio without horizontal padding: "
            + loadedSvg.getWidth() + "x" + loadedSvg.getHeight());

        Path pngLogo = stageOut.resolve("wide-badge.png");
        BufferedImage rawWide = new BufferedImage(300, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = rawWide.createGraphics();
        pg.setColor(new Color(30, 144, 255));
        pg.fillRoundRect(0, 0, 300, 100, 24, 24);
        pg.dispose();
        ImageIO.write(rawWide, "png", pngLogo.toFile());

        BufferedImage loadedPng = SchoolBranding.loadLogo(pngLogo, 180, 100);
        check(loadedPng.getWidth() == 180 && loadedPng.getHeight() == 60,
            "3:1 PNG scales proportionally: " + loadedPng.getWidth() + "x" + loadedPng.getHeight());

        // 2. ProcessBuilder environment wiring
        ProcessBuilder pb = new ProcessBuilder("not-started");
        Launcher.applySchoolBranding(pb, "  山东大学（威海）  ", svgLogo);
        check("山东大学（威海）".equals(pb.environment().get(SchoolBranding.ENV_NAME)), "trimmed school name set");
        check(svgLogo.toString().equals(pb.environment().get(SchoolBranding.ENV_LOGO)), "normalized logo path set");

        Launcher.applySchoolBranding(pb, "   ", stageOut.resolve("missing.png"));
        check(!pb.environment().containsKey(SchoolBranding.ENV_NAME), "blank school name cleared");
        check(!pb.environment().containsKey(SchoolBranding.ENV_LOGO), "missing logo cleared");

        // 3. Render SplashPresentation with and without school branding
        ContestService.Loaded loaded = ContestService.load(demoXml);
        ContestService.Prepared prepared = ContestService.prepare(
            loaded, Set.of(), 1, 2, 1, loaded.freezeMinutes, stageOut.resolve("splash-feed.ndjson"));
        Contest contest = DiskContestSource.loadContest(prepared.feed.toFile(), null);

        try {
            // 3a. No branding: bottom center (excluding bottom-right dark-gray version) should be clean black
            System.setProperty(SchoolBranding.PROP_NAME, "");
            System.setProperty(SchoolBranding.PROP_LOGO, "");
            SplashPresentation cleanSplash = new SplashPresentation();
            cleanSplash.setContest(contest);
            cleanSplash.setSize(new Dimension(1920, 1080));
            cleanSplash.init();

            BufferedImage cleanCanvas = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
            Graphics2D cg = cleanCanvas.createGraphics();
            cg.setColor(Color.BLACK);
            cg.fillRect(0, 0, 1920, 1080);
            cleanSplash.paint(cg);
            cg.dispose();

            ImageIO.write(cleanCanvas, "png", stageOut.resolve("splash-clean-preview.png").toFile());
            check(countNonBlackPixels(cleanCanvas, 200, 40, 1720, 250) > 100, "contest title rendered");
            check(countNonBlackPixels(cleanCanvas, 300, 300, 1620, 895) > 500, "ICPC Foundation logo preserved");
            check(countNonBlackPixels(cleanCanvas, 350, 910, 1570, 1040) == 0,
                "legacy Concept by / Implementation by credits removed when school branding unset");

            // 3b. With school emblem + Chinese school name
            System.setProperty(SchoolBranding.PROP_NAME, "山东大学（威海）");
            System.setProperty(SchoolBranding.PROP_LOGO, svgLogo.toString());
            SplashPresentation brandedSplash = new SplashPresentation();
            brandedSplash.setContest(contest);
            brandedSplash.setSize(new Dimension(1920, 1080));
            brandedSplash.init();

            BufferedImage brandedCanvas = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
            Graphics2D bg = brandedCanvas.createGraphics();
            bg.setColor(Color.BLACK);
            bg.fillRect(0, 0, 1920, 1080);
            brandedSplash.paint(bg);
            bg.dispose();

            check(countNonBlackPixels(brandedCanvas, 200, 40, 1720, 250) > 100, "contest title rendered with branding");
            check(countNonBlackPixels(brandedCanvas, 300, 260, 1620, 790) > 500, "ICPC Foundation logo preserved above branding");
            check(countNonBlackPixels(brandedCanvas, 450, 860, 1470, 1035) > 250, "school emblem and name rendered in bottom zone");

            Path previewOut = stageOut.resolve("splash-branded-preview.png");
            ImageIO.write(brandedCanvas, "png", previewOut.toFile());
            System.out.println("Preview saved: " + previewOut);
        } finally {
            System.clearProperty(SchoolBranding.PROP_NAME);
            System.clearProperty(SchoolBranding.PROP_LOGO);
        }

        System.out.println("PASS " + checks + " splash branding and layout checks");
    }
}

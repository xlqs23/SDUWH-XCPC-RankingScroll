import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
import org.icpc.tools.presentation.contest.internal.ICPCFont;
import org.icpc.tools.presentation.contest.internal.TextHelper;

/** Verify the vendor renderer's existing SVG emoji path without changing its fonts. */
public final class EmojiRenderTest {
    public static void main(String[] args) throws Exception {
        BufferedImage image = new BufferedImage(800, 180, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(25, 30, 38));
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        Font original = ICPCFont.deriveFont(Font.PLAIN, 36);
        graphics.setFont(original);
        graphics.setColor(Color.WHITE);
        new TextHelper(graphics, "\u2b50 Team Alpha \u6d4b\u8bd5\u961f\u4f0d").drawFit(20, 20, 760);
        new TextHelper(graphics, "Team Alpha \u6d4b\u8bd5\u961f\u4f0d").drawFit(20, 95, 760);
        if (!graphics.getFont().equals(original)) throw new AssertionError("Original font changed");
        graphics.dispose();
        int goldPixels = 0;
        for (int y = 10; y < 85; y++) for (int x = 10; x < 90; x++) {
            Color color = new Color(image.getRGB(x, y), true);
            if (color.getRed() > 230 && color.getGreen() > 110 && color.getGreen() < 210 && color.getBlue() < 100) goldPixels++;
        }
        if (goldPixels < 100) throw new AssertionError("Star emoji was not rendered as the bundled gold SVG: " + goldPixels);
        Path output = Path.of(args[0]);
        Files.createDirectories(output.toAbsolutePath().getParent());
        ImageIO.write(image, "png", output.toFile());
        System.out.println("PASS: vendor TextHelper renders gold SVG star; gold pixels=" + goldPixels);
        System.out.println("Original font=" + original.getFontName() + "; original canDisplay=" + original.canDisplay(0x2b50));
        for (String family : new String[]{"Segoe UI Emoji", "Segoe UI Symbol", "Microsoft YaHei UI"}) {
            Font font = new Font(family, Font.PLAIN, 16);
            System.out.println(family + " resolved=" + font.getFamily() + "; canDisplay=" + font.canDisplay(0x2b50));
        }
    }
}

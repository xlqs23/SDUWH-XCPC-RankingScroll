package xcpc;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;
import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.view.FloatSize;
import org.icpc.tools.contest.model.internal.SVGUtil;
import org.icpc.tools.presentation.contest.internal.ImageScaler;

/** Shared school name and emblem loader for the launcher preview and Resolver splash screen. */
public final class SchoolBranding {
    public static final String ENV_NAME = "XCPC_SCHOOL_NAME";
    public static final String ENV_LOGO = "XCPC_SCHOOL_LOGO";
    public static final String PROP_NAME = "xcpc.school.name";
    public static final String PROP_LOGO = "xcpc.school.logo";

    private SchoolBranding() {}

    public static String configuredName() {
        String prop = System.getProperty(PROP_NAME);
        if (prop != null) return prop.strip();
        String env = System.getenv(ENV_NAME);
        return env == null ? "" : env.strip();
    }

    public static Path configuredLogoPath() {
        String raw = System.getProperty(PROP_LOGO);
        if (raw == null) raw = System.getenv(ENV_LOGO);
        if (raw == null || raw.isBlank()) return null;
        try {
            Path p = Path.of(raw.strip()).toAbsolutePath().normalize();
            return Files.isRegularFile(p) ? p : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean isSupportedImageFile(Path path) {
        if (path == null || !Files.isRegularFile(path)) return false;
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".png") || name.endsWith(".svg") || name.endsWith(".jpg")
            || name.endsWith(".jpeg") || name.endsWith(".bmp") || name.endsWith(".gif");
    }

    public static BufferedImage loadLogo(Path path, int maxWidth, int maxHeight) throws Exception {
        if (path == null || !Files.isRegularFile(path)) {
            throw new IOException("找不到校徽图片：" + path);
        }
        int boundW = Math.max(1, maxWidth);
        int boundH = Math.max(1, maxHeight);
        String fileName = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".svg")) {
            SVGDocument svg = SVGUtil.loadSVG(path.toFile());
            if (svg == null) throw new IOException("无法解析 SVG 校徽文件：" + path.getFileName());
            FloatSize size = svg.size();
            float rawW = size != null && size.width > 0 ? size.width : boundH;
            float rawH = size != null && size.height > 0 ? size.height : boundH;
            double scale = Math.min((double) boundW / rawW, (double) boundH / rawH);
            int targetW = Math.max(1, (int) Math.round(rawW * scale));
            int targetH = Math.max(1, (int) Math.round(rawH * scale));
            BufferedImage rendered = SVGUtil.convertSVG(svg, targetW, targetH);
            if (rendered == null) throw new IOException("无法渲染 SVG 校徽文件：" + path.getFileName());
            return rendered;
        }
        BufferedImage raw = ImageIO.read(path.toFile());
        if (raw == null || raw.getWidth() <= 0 || raw.getHeight() <= 0) {
            throw new IOException("不支持的图片格式或文件已损坏：" + path.getFileName());
        }
        return ImageScaler.scaleImage(raw, (double) boundW, (double) boundH);
    }
}

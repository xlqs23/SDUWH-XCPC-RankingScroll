package xcpc;

import java.awt.Font;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.icpc.tools.presentation.contest.internal.ICPCFont;

/** Headless checks: no child process or application window is opened. */
public final class ResolverFontTest {
    private static ProcessBuilder child() {
        ProcessBuilder child = new ProcessBuilder("not-started");
        child.environment().remove("ICPC_FONT");
        return child;
    }
    public static void main(String[] args) throws Exception {
        Method apply = Launcher.class.getDeclaredMethod("applyResolverFont", ProcessBuilder.class);
        apply.setAccessible(true);
        Font original = ICPCFont.getMasterFont();
        Field master = ICPCFont.class.getDeclaredField("MASTER_FONT");
        master.setAccessible(true);
        try {
            ProcessBuilder bundled = child();
            apply.invoke(null, bundled);
            boolean needsFallback = original == null || !original.canDisplay('中') || !original.canDisplay('文');
            if (needsFallback != bundled.environment().containsKey("ICPC_FONT"))
                throw new AssertionError("Bundled font coverage was not respected");

            Font chinese = new Font("Microsoft YaHei", Font.PLAIN, 20);
            if (!chinese.canDisplay('中') || !chinese.canDisplay('文'))
                throw new AssertionError("Test host needs Microsoft YaHei");
            master.set(null, chinese);
            ProcessBuilder supported = child();
            apply.invoke(null, supported);
            if (supported.environment().containsKey("ICPC_FONT"))
                throw new AssertionError("A Chinese-capable bundled font was overridden");

            Font latin = new Font("Arial", Font.PLAIN, 20);
            if (latin.canDisplay('中') && latin.canDisplay('文'))
                throw new AssertionError("Test host Arial unexpectedly covers Chinese");
            master.set(null, latin);
            ProcessBuilder unsupported = child();
            apply.invoke(null, unsupported);
            if (!"Microsoft YaHei".equals(unsupported.environment().get("ICPC_FONT")))
                throw new AssertionError("Missing Chinese coverage did not select system font");

            ProcessBuilder customized = child();
            customized.environment().put("ICPC_FONT", "User custom font");
            apply.invoke(null, customized);
            if (!"User custom font".equals(customized.environment().get("ICPC_FONT")))
                throw new AssertionError("Explicit user font was overwritten");
            System.out.println("PASS: bundled font, Chinese font preservation, fallback, and explicit override");
            System.out.println("Bundled font=" + (original == null ? "none" : original.getFontName())
                + "; fallback needed=" + needsFallback);
        } finally {
            master.set(null, original);
        }
    }
}

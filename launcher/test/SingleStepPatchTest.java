import java.lang.reflect.*;
import java.util.*;
import org.icpc.tools.contest.model.internal.ResolveInfo;

/** No UI is opened: exercises the exact bundled command-line parser by reflection. */
public final class SingleStepPatchTest {
    public static void main(String[] args) throws Exception {
        Class<?> resolver = Class.forName("org.icpc.tools.resolver.Resolver");
        Constructor<?> constructor = resolver.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object instance = constructor.newInstance();
        Method process = resolver.getDeclaredMethod("processOption", String.class, List.class, ResolveInfo.class);
        process.setAccessible(true);
        for (int input : new int[]{1, 2, 25}) {
            ResolveInfo info = new ResolveInfo();
            Object recognized = process.invoke(instance, "--singleStep", List.of(input), info);
            if (!Boolean.TRUE.equals(recognized) || info.getSingleStepRow() != input - 1)
                throw new AssertionError("--singleStep " + input + " => " + info.getSingleStepRow());
        }
        ResolveInfo invalid = new ResolveInfo();
        int initial = invalid.getSingleStepRow();
        process.invoke(instance, "--singleStep", List.of(0), invalid);
        if (invalid.getSingleStepRow() != initial) throw new AssertionError("Invalid zero was accepted");
        ResolveInfo all = new ResolveInfo();
        process.invoke(instance, "--singleStep", List.of(), all);
        if (all.getSingleStepRow() != Integer.MAX_VALUE) throw new AssertionError("All-step behavior changed");
        System.out.println("PASS: --singleStep 1/2/25 => 0/1/24; invalid 0 rejected; bare option still means all");
    }
}

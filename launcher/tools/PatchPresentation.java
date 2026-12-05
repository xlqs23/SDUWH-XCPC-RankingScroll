import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.InvokeDynamicInsnNode;
import jdk.internal.org.objectweb.asm.tree.JumpInsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/** Build-time only: replace rank-to-text conversion, without editing the vendor jar. */
public final class PatchPresentation {
    private static final String PREFIX = "org/icpc/tools/presentation/contest/internal/scoreboard/";

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Expected vendor presentations.jar and output compatibility.jar");
        }
        Path target = Path.of(args[1]);
        Files.createDirectories(target.toAbsolutePath().getParent());
        Map<String, Integer> expected = Map.of(
            PREFIX + "AbstractScoreboardPresentation.class", 1,
            PREFIX + "ScoreboardPresentation.class", 3);
        try (ZipFile vendor = new ZipFile(args[0]);
             ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(target))) {
            for (Map.Entry<String, Integer> entry : expected.entrySet()) {
                ZipEntry original = vendor.getEntry(entry.getKey());
                if (original == null) throw new IllegalStateException("Unsupported Resolver: " + entry.getKey());
                byte[] bytes = vendor.getInputStream(original).readAllBytes();
                ClassNode clazz = new ClassNode(Opcodes.ASM8);
                new ClassReader(bytes).accept(clazz, 0);
                int patched = 0;
                for (MethodNode method : clazz.methods) {
                    for (AbstractInsnNode instruction : method.instructions.toArray()) {
                        if (!(instruction instanceof MethodInsnNode rank)
                            || !rank.owner.equals("org/icpc/tools/contest/model/IStanding")
                            || !rank.name.equals("getRank") || !rank.desc.equals("()I")) continue;
                        AbstractInsnNode next = instruction.getNext();
                        while (next != null && next.getOpcode() < 0) next = next.getNext();
                        if (!(next instanceof InvokeDynamicInsnNode concat)
                            || !concat.desc.equals("(I)Ljava/lang/String;")
                            || concat.bsmArgs.length != 1) {
                            throw new IllegalStateException("Unsupported rank conversion in " + clazz.name + "." + method.name);
                        }
                        String recipe = String.valueOf(concat.bsmArgs[0]);
                        String replacement;
                        if (recipe.equals("\u0001")) replacement = "format";
                        else if (recipe.equals("# \u0001")) replacement = "formatInfo";
                        else throw new IllegalStateException("Unexpected rank format: " + recipe);
                        method.instructions.set(next, new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "xcpc/RankDisplay", replacement, "(I)Ljava/lang/String;", false));
                        patched++;
                    }
                }
                if (patched != entry.getValue()) {
                    throw new IllegalStateException("Unsupported Resolver: expected " + entry.getValue()
                        + " conversions in " + clazz.name + ", found " + patched);
                }
                // Replacement has the same stack shape, so the original frames remain valid.
                ClassWriter writer = new ClassWriter(0);
                clazz.accept(writer);
                output.putNextEntry(new ZipEntry(entry.getKey()));
                output.write(writer.toByteArray());
                output.closeEntry();
                System.out.println("Patched " + patched + " rank text conversions: " + clazz.name);
            }
            // The vendor subtracts one from --singleStep before checking <= 0,
            // accidentally rejecting a valid first row. Accept zero, retain all other validation.
            String resolverClass = "org/icpc/tools/resolver/Resolver.class";
            try (ZipFile resolver = new ZipFile(Path.of(args[0]).resolveSibling("resolver.jar").toFile())) {
                ClassNode clazz = new ClassNode(Opcodes.ASM8);
                new ClassReader(resolver.getInputStream(resolver.getEntry(resolverClass)).readAllBytes()).accept(clazz, 0);
                int patched = 0;
                for (MethodNode method : clazz.methods) {
                    if (!method.name.equals("processOption") || !method.desc.equals("(Ljava/lang/String;Ljava/util/List;Lorg/icpc/tools/contest/model/internal/ResolveInfo;)Z")) continue;
                    for (AbstractInsnNode instruction : method.instructions.toArray()) {
                        if (!(instruction instanceof LdcInsnNode text)
                            || !"Illegal --singleStep value ignored".equals(text.cst)) continue;
                        AbstractInsnNode before = instruction.getPrevious();
                        while (before != null && before.getOpcode() < 0) before = before.getPrevious();
                        if (before == null || before.getOpcode() != Opcodes.ICONST_3)
                            throw new IllegalStateException("Unsupported single-step validation logging");
                        before = before.getPrevious();
                        while (before != null && before.getOpcode() < 0) before = before.getPrevious();
                        if (!(before instanceof JumpInsnNode jump) || jump.getOpcode() != Opcodes.IFGT)
                            throw new IllegalStateException("Unsupported single-step validation branch");
                        AbstractInsnNode subtraction = jump.getPrevious();
                        int subtractCount = 0;
                        for (int n = 0; subtraction != null && n < 8; n++, subtraction = subtraction.getPrevious())
                            if (subtraction.getOpcode() == Opcodes.ISUB) subtractCount++;
                        if (subtractCount != 1) throw new IllegalStateException("Single-step zero-based conversion not found");
                        method.instructions.set(jump, new JumpInsnNode(Opcodes.IFGE, jump.label));
                        patched++;
                    }
                }
                if (patched != 1) throw new IllegalStateException("Expected one single-step boundary fix, found " + patched);
                ClassWriter writer = new ClassWriter(0);
                clazz.accept(writer);
                output.putNextEntry(new ZipEntry(resolverClass));
                output.write(writer.toByteArray());
                output.closeEntry();
                System.out.println("Patched 1 single-step boundary: " + clazz.name);
            }
        }
    }
}

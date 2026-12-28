package com.goodcontent.watercollection;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.*;

import static org.junit.jupiter.api.Assertions.*;

final class ReflectionBoundaryTest {
    private static final Pattern BANNED_IMPORT = Pattern.compile("(?m)^\\s*import\\s+(?:static\\s+)?(?:java\\.lang\\.reflect\\.|kotlin\\.reflect\\.|java\\.lang\\.invoke\\.(?:MethodHandles|VarHandle)\\b|(?:sun|jdk\\.internal)\\.misc\\.Unsafe\\b)");
    private static List<Path> roots(String property) {
        return Pattern.compile(Pattern.quote(File.pathSeparator)).splitAsStream(System.getProperty(property, ""))
                .filter(path -> !path.isBlank()).map(Path::of).filter(Files::isDirectory).toList();
    }

    @Test void productionSourcesDoNotUseReflection() throws Exception {
        var roots = roots("water.main.sources");
        assertFalse(roots.isEmpty(), "Bind main Java sources from Gradle");
        for (Path root : roots) try (var files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".java")).toList()) {
                String code = Files.readString(file).replaceAll("(?s)/\\*.*?\\*/|//[^\\n]*|\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'", " ");
                assertFalse(BANNED_IMPORT.matcher(code).find(), file.toString());
            }
        }
    }

    @Test void compiledProductionClassesDoNotReferenceReflection() throws Exception {
        var roots = roots("water.main.classes");
        assertFalse(roots.isEmpty(), "Bind main class outputs from Gradle");
        int inspected = 0;
        for (Path root : roots) try (var files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".class")).toList()) {
                var violations = violations(Files.readAllBytes(file));
                assertTrue(violations.isEmpty(), () -> file + ": " + violations);
                inspected++;
            }
        }
        assertTrue(inspected > 0, "No production bytecode inspected");
    }

    static List<String> violations(byte[] bytes) {
        var result = new ArrayList<String>();
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public FieldVisitor visitField(int access, String name, String desc, String sig, Object value) {
                if (forbiddenDescriptor(desc)) result.add(name + desc);
                return null;
            }
            @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exceptions) {
                if (forbiddenDescriptor(desc)) result.add(name + desc);
                return new MethodVisitor(Opcodes.ASM9) {
                    private void member(String owner, String name, String desc) {
                        if (forbiddenOwner(owner) || forbiddenDescriptor(desc) || (owner.equals("java/lang/ClassLoader") && name.equals("loadClass"))
                                || (owner.equals("java/lang/Class") &&
                                (name.equals("forName") || name.equals("newInstance") || name.matches("get(Declared)?(Field|Method|Constructor|Classes|Annotation)s?"))))
                            result.add(owner + '.' + name + desc);
                    }
                    @Override public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) { member(owner, name, desc); }
                    @Override public void visitFieldInsn(int opcode, String owner, String name, String desc) { member(owner, name, desc); }
                    @Override public void visitTypeInsn(int opcode, String type) { if (forbiddenOwner(type) || forbiddenDescriptor(type)) result.add(type); }
                    @Override public void visitLdcInsn(Object value) { operand(value); }
                    @Override public void visitInvokeDynamicInsn(String name, String desc, Handle bootstrap, Object... args) {
                        boolean compilerBootstrap = bootstrap.getTag() == Opcodes.H_INVOKESTATIC && switch (bootstrap.getOwner()) {
                            case "java/lang/invoke/LambdaMetafactory" -> List.of("metafactory", "altMetafactory").contains(bootstrap.getName());
                            case "java/lang/invoke/StringConcatFactory" -> List.of("makeConcat", "makeConcatWithConstants").contains(bootstrap.getName());
                            case "java/lang/runtime/ObjectMethods" -> bootstrap.getName().equals("bootstrap");
                            default -> false;
                        };
                        if (!compilerBootstrap) operand(bootstrap);
                        for (Object value : args) operand(value);
                    }
                    private void operand(Object value) {
                        if (value instanceof Handle h) member(h.getOwner(), h.getName(), h.getDesc());
                        if (value instanceof Type t && forbiddenDescriptor(t.getDescriptor())) result.add(t.getDescriptor());
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return List.copyOf(result);
    }

    private static boolean forbiddenDescriptor(String descriptor) {
        return Pattern.compile("L([^;]+);").matcher(descriptor).results().anyMatch(m -> forbiddenOwner(m.group(1)));
    }
    private static boolean forbiddenOwner(String owner) {
        return owner.startsWith("java/lang/reflect/") || owner.startsWith("kotlin/reflect/")
                || owner.equals("java/lang/invoke/MethodHandles") || owner.startsWith("java/lang/invoke/MethodHandles$")
                || owner.equals("java/lang/invoke/VarHandle") || owner.equals("sun/misc/Unsafe") || owner.equals("jdk/internal/misc/Unsafe");
    }

    @Test void symbolicScanDistinguishesInvocationFromTextAndLambdaLinkage() throws Exception {
        assertTrue(violations(fixture(Harmless.class)).isEmpty());
        assertFalse(violations(fixture(Disallowed.class)).isEmpty());
    }
    private static byte[] fixture(Class<?> type) throws Exception {
        try (var in = type.getResourceAsStream('/' + type.getName().replace('.', '/') + ".class")) {
            return in.readAllBytes();
        }
    }
    static final class Harmless {
        void getFieldOfView() {}
        Runnable marker() { return this::getFieldOfView; }
        String text() { return "getDeclaredMethod java/lang/reflect"; }
    }
    static final class Disallowed {
        Object suppliedType(Class<?> type) throws ReflectiveOperationException { return type.newInstance(); }
    }
}

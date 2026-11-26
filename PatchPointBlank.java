import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Point Blank 2.2.0 综合修复：
 * 1) tryDraw / getControllers：非枪物品不再进入拔枪逻辑
 * 2) AmmoCount：fireMode 为空时不 NPE
 * 3) 禁用热键栏“延迟切换”，避免拔枪/收枪动画卡住后无法切物品
 */
public class PatchPointBlank implements Opcodes {

    private static final Map<String, Function<byte[], byte[]>> PATCHERS = new HashMap<>();

    static {
        PATCHERS.put(
                "com/vicmatskiv/pointblank/client/GunClientState.class",
                PatchPointBlank::patchGunClientState);
        PATCHERS.put(
                "com/vicmatskiv/pointblank/client/DynamicGeoListener.class",
                PatchPointBlank::patchDynamicGeoListener);
        PATCHERS.put(
                "com/vicmatskiv/pointblank/item/AmmoCount.class",
                PatchPointBlank::patchAmmoCount);
        PATCHERS.put(
                "com/vicmatskiv/pointblank/client/GunHandSwapCoordinator.class",
                PatchPointBlank::patchGunHandSwapCoordinator);
    }

    /**
     * 入口：从备份或当前 jar 打补丁。
     */
    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("用法: java PatchPointBlank <pointblank.jar>");
            System.exit(1);
        }
        Path jarPath = Path.of(args[0]).toAbsolutePath();
        Path backup = jarPath.resolveSibling(jarPath.getFileName() + ".bak");
        if (Files.exists(backup)) {
            Files.copy(backup, jarPath, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("已从备份还原: " + backup);
        } else {
            Files.copy(jarPath, backup);
            System.out.println("已创建备份: " + backup);
        }

        Path tempJar = jarPath.resolveSibling(jarPath.getFileName() + ".patched");
        int patchedCount = 0;
        try (JarFile jar = new JarFile(jarPath.toFile());
                JarOutputStream out = new JarOutputStream(Files.newOutputStream(tempJar))) {
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                out.putNextEntry(new ZipEntry(entry.getName()));
                try (InputStream in = jar.getInputStream(entry)) {
                    Function<byte[], byte[]> patcher = PATCHERS.get(entry.getName());
                    if (patcher != null) {
                        byte[] original = in.readAllBytes();
                        byte[] fixed = patcher.apply(original);
                        out.write(fixed);
                        patchedCount++;
                        System.out.println("已修补: " + entry.getName()
                                + " (" + original.length + " -> " + fixed.length + ")");
                    } else {
                        in.transferTo(out);
                    }
                }
                out.closeEntry();
            }
        }

        if (patchedCount != PATCHERS.size()) {
            Files.deleteIfExists(tempJar);
            throw new IllegalStateException("只修补了 " + patchedCount + "/" + PATCHERS.size() + " 个类");
        }
        Files.move(tempJar, jarPath, StandardCopyOption.REPLACE_EXISTING);
        System.out.println("修补完成: " + jarPath);
    }

    private static ClassWriter writer(ClassReader reader) {
        return new ClassWriter(reader, ClassWriter.COMPUTE_FRAMES) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                return "java/lang/Object";
            }
        };
    }

    /**
     * tryDraw：ItemStack 不是 GunItem 时直接返回 false。
     */
    private static byte[] patchGunClientState(byte[] input) {
        ClassReader reader = new ClassReader(input);
        ClassWriter cw = writer(reader);
        reader.accept(new ClassVisitor(ASM9, cw) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                MethodVisitor target = super.visitMethod(access, name, descriptor, signature, exceptions);
                if ("tryDraw".equals(name)
                        && "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)Z"
                                .equals(descriptor)) {
                    return new GuardedRewrite(target) {
                        @Override
                        protected void writeBody(MethodVisitor mv) {
                            Label isGun = new Label();
                            mv.visitVarInsn(ALOAD, 2);
                            mv.visitMethodInsn(INVOKEVIRTUAL,
                                    "net/minecraft/world/item/ItemStack",
                                    "getItem",
                                    "()Lnet/minecraft/world/item/Item;",
                                    false);
                            mv.visitTypeInsn(INSTANCEOF, "com/vicmatskiv/pointblank/item/GunItem");
                            mv.visitJumpInsn(IFNE, isGun);
                            mv.visitInsn(ICONST_0);
                            mv.visitInsn(IRETURN);
                            mv.visitLabel(isGun);

                            // 原逻辑
                            mv.visitTypeInsn(NEW, "com/vicmatskiv/pointblank/client/GunClientState$Context");
                            mv.visitInsn(DUP);
                            mv.visitVarInsn(ALOAD, 0);
                            mv.visitVarInsn(ALOAD, 1);
                            mv.visitVarInsn(ALOAD, 2);
                            mv.visitMethodInsn(INVOKESPECIAL,
                                    "com/vicmatskiv/pointblank/client/GunClientState$Context",
                                    "<init>",
                                    "(Lcom/vicmatskiv/pointblank/client/GunClientState;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)V",
                                    false);
                            mv.visitVarInsn(ASTORE, 3);
                            mv.visitVarInsn(ALOAD, 0);
                            mv.visitFieldInsn(GETFIELD,
                                    "com/vicmatskiv/pointblank/client/GunClientState",
                                    "stateMachine",
                                    "Lcom/vicmatskiv/pointblank/util/StateMachine;");
                            mv.visitVarInsn(ALOAD, 3);
                            mv.visitFieldInsn(GETSTATIC,
                                    "com/vicmatskiv/pointblank/client/GunClientState$FireState",
                                    "DRAW",
                                    "Lcom/vicmatskiv/pointblank/client/GunClientState$FireState;");
                            mv.visitMethodInsn(INVOKEVIRTUAL,
                                    "com/vicmatskiv/pointblank/util/StateMachine",
                                    "setState",
                                    "(Ljava/lang/Object;Ljava/lang/Enum;)Ljava/lang/Enum;",
                                    false);
                            Label notNull = new Label();
                            Label end = new Label();
                            mv.visitJumpInsn(IFNULL, notNull);
                            mv.visitInsn(ICONST_1);
                            mv.visitJumpInsn(GOTO, end);
                            mv.visitLabel(notNull);
                            mv.visitInsn(ICONST_0);
                            mv.visitLabel(end);
                            mv.visitInsn(IRETURN);
                        }
                    };
                }
                return target;
            }
        }, ClassReader.EXPAND_FRAMES);
        return cw.toByteArray();
    }

    /**
     * getControllers：非 GunItem 返回 emptyMap。
     */
    private static byte[] patchDynamicGeoListener(byte[] input) {
        ClassReader reader = new ClassReader(input);
        ClassWriter cw = writer(reader);
        reader.accept(new ClassVisitor(ASM9, cw) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                MethodVisitor target = super.visitMethod(access, name, descriptor, signature, exceptions);
                if ("getControllers".equals(name)
                        && "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)Ljava/util/Map;"
                                .equals(descriptor)) {
                    return new GuardedRewrite(target) {
                        @Override
                        protected void writeBody(MethodVisitor mv) {
                            mv.visitVarInsn(ALOAD, 1);
                            mv.visitMethodInsn(INVOKEVIRTUAL,
                                    "net/minecraft/world/item/ItemStack",
                                    "getItem",
                                    "()Lnet/minecraft/world/item/Item;",
                                    false);
                            mv.visitVarInsn(ASTORE, 2);
                            mv.visitVarInsn(ALOAD, 2);
                            mv.visitTypeInsn(INSTANCEOF, "com/vicmatskiv/pointblank/item/GunItem");
                            Label isGun = new Label();
                            mv.visitJumpInsn(IFNE, isGun);
                            mv.visitMethodInsn(INVOKESTATIC,
                                    "java/util/Collections",
                                    "emptyMap",
                                    "()Ljava/util/Map;",
                                    false);
                            mv.visitInsn(ARETURN);
                            mv.visitLabel(isGun);
                            mv.visitVarInsn(ALOAD, 2);
                            mv.visitTypeInsn(CHECKCAST, "com/vicmatskiv/pointblank/item/GunItem");
                            mv.visitVarInsn(ASTORE, 2);
                            mv.visitVarInsn(ALOAD, 0);
                            mv.visitTypeInsn(INSTANCEOF, "net/minecraft/world/entity/player/Player");
                            Label notPlayer = new Label();
                            mv.visitJumpInsn(IFEQ, notPlayer);
                            mv.visitVarInsn(ALOAD, 0);
                            mv.visitTypeInsn(CHECKCAST, "net/minecraft/world/entity/player/Player");
                            mv.visitVarInsn(ASTORE, 4);
                            mv.visitVarInsn(ALOAD, 4);
                            mv.visitVarInsn(ALOAD, 1);
                            mv.visitMethodInsn(INVOKESTATIC,
                                    "com/vicmatskiv/pointblank/item/GunItem",
                                    "resolveFirstPersonDisplayContext",
                                    "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemDisplayContext;",
                                    false);
                            Label after = new Label();
                            mv.visitJumpInsn(GOTO, after);
                            mv.visitLabel(notPlayer);
                            mv.visitInsn(ACONST_NULL);
                            mv.visitLabel(after);
                            mv.visitVarInsn(ASTORE, 3);
                            mv.visitVarInsn(ALOAD, 2);
                            mv.visitVarInsn(ALOAD, 1);
                            mv.visitVarInsn(ALOAD, 3);
                            mv.visitMethodInsn(INVOKEVIRTUAL,
                                    "com/vicmatskiv/pointblank/item/GunItem",
                                    "getGeoAnimationControllers",
                                    "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;)Ljava/util/Map;",
                                    false);
                            mv.visitInsn(ARETURN);
                        }
                    };
                }
                return target;
            }
        }, ClassReader.EXPAND_FRAMES);
        return cw.toByteArray();
    }

    /**
     * 在 AmmoCount.get 开头插入 null 检查，其余保留原字节码。
     */
    private static byte[] patchAmmoCount(byte[] input) {
        ClassReader reader = new ClassReader(input);
        ClassWriter cw = writer(reader);
        reader.accept(new ClassVisitor(ASM9, cw) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                if ("get".equals(name)
                        && "(Lcom/vicmatskiv/pointblank/item/FireModeInstance;)Ljava/util/concurrent/atomic/AtomicInteger;"
                                .equals(descriptor)) {
                    return new MethodVisitor(ASM9, mv) {
                        private boolean injected;

                        @Override
                        public void visitCode() {
                            super.visitCode();
                            if (injected) {
                                return;
                            }
                            injected = true;
                            Label ok = new Label();
                            mv.visitVarInsn(ALOAD, 1);
                            mv.visitJumpInsn(IFNONNULL, ok);
                            mv.visitTypeInsn(NEW, "java/util/concurrent/atomic/AtomicInteger");
                            mv.visitInsn(DUP);
                            mv.visitInsn(ICONST_0);
                            mv.visitMethodInsn(INVOKESPECIAL,
                                    "java/util/concurrent/atomic/AtomicInteger",
                                    "<init>",
                                    "(I)V",
                                    false);
                            mv.visitInsn(ARETURN);
                            mv.visitLabel(ok);
                        }
                    };
                }
                return mv;
            }
        }, 0);
        return cw.toByteArray();
    }

    /**
     * 禁用延迟切枪：相关方法直接返回 false，热键栏立即切换。
     */
    private static byte[] patchGunHandSwapCoordinator(byte[] input) {
        ClassReader reader = new ClassReader(input);
        ClassWriter cw = writer(reader);
        reader.accept(new ClassVisitor(ASM9, cw) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                MethodVisitor target = super.visitMethod(access, name, descriptor, signature, exceptions);
                boolean forceFalse =
                        ("tryQueueDeferredMainHandSlotChange".equals(name)
                                && "(Lnet/minecraft/client/player/LocalPlayer;I)Z".equals(descriptor))
                        || ("tryQueueDeferredOffhandSwap".equals(name)
                                && "(Lnet/minecraft/client/player/LocalPlayer;Ljava/lang/Runnable;)Z"
                                        .equals(descriptor))
                        || ("blocksMainHandActions".equals(name)
                                && "(Lnet/minecraft/world/entity/player/Player;)Z".equals(descriptor))
                        || ("blocksOffhandActions".equals(name)
                                && "(Lnet/minecraft/world/entity/player/Player;)Z".equals(descriptor));
                if (forceFalse) {
                    return new GuardedRewrite(target) {
                        @Override
                        protected void writeBody(MethodVisitor mv) {
                            mv.visitInsn(ICONST_0);
                            mv.visitInsn(IRETURN);
                        }
                    };
                }
                return target;
            }
        }, ClassReader.EXPAND_FRAMES);
        return cw.toByteArray();
    }

    /**
     * 丢弃原方法体，写入自定义实现。
     */
    private abstract static class GuardedRewrite extends MethodVisitor {
        private final MethodVisitor target;
        private boolean written;

        GuardedRewrite(MethodVisitor target) {
            super(ASM9, null);
            this.target = target;
        }

        protected abstract void writeBody(MethodVisitor mv);

        @Override
        public void visitCode() {
            if (written) {
                return;
            }
            written = true;
            target.visitCode();
            writeBody(target);
            target.visitMaxs(0, 0);
            target.visitEnd();
        }

        @Override
        public void visitEnd() {
            if (!written) {
                visitCode();
            }
        }
    }
}

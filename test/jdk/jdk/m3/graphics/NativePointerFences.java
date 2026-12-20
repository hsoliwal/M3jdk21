/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Hitesh Soliwal and contributors
 */

/*
 * @test
 * @summary Every method that passes the native pointer of an object to native code keeps that
 *          object reachable with a fence, so that its cleaner cannot free it during the call
 * @modules java.base/jdk.internal.org.objectweb.asm
 *          java.base/jdk.internal.org.objectweb.asm.tree
 *          java.base/jdk.internal.org.objectweb.asm.tree.analysis
 *          jdk.m3.graphics
 * @run main NativePointerFences
 */

import java.io.InputStream;
import java.lang.module.ModuleReader;
import java.util.HashSet;
import java.util.Set;

import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;
import jdk.internal.org.objectweb.asm.tree.analysis.Analyzer;
import jdk.internal.org.objectweb.asm.tree.analysis.Frame;
import jdk.internal.org.objectweb.asm.tree.analysis.SourceInterpreter;
import jdk.internal.org.objectweb.asm.tree.analysis.SourceValue;

import jdk.m3.graphics.impl.M3Library;

public class NativePointerFences {
    private static final String PREFIX = "jdk/m3/graphics/";
    /** It holds the pointer as a number: the object is already unreachable when it runs. */
    private static final String CLEANER = PREFIX + "impl/M3Managed$CleanerThunk";

    private static int checked;
    private static int failures;

    public static void main(String[] args) throws Exception {
        Module module = M3Library.class.getModule();
        try (ModuleReader reader = module.getLayer().configuration()
                .findModule(module.getName()).orElseThrow().reference().open()) {
            for (String name : reader.list().filter(n -> n.endsWith(".class")).toList()) {
                ClassNode node = new ClassNode();
                try (InputStream in = reader.open(name).orElseThrow()) {
                    new ClassReader(in).accept(node, 0);
                }
                for (MethodNode method : node.methods) {
                    check(node.name, method);
                }
            }
        }
        System.out.println(checked + " methods pass the native pointer of an object");
        if (failures > 0) {
            throw new AssertionError(failures + " methods without a fence");
        }
        if (checked < 500) {
            throw new AssertionError("only " + checked + " methods recognized");
        }
    }

    private static void check(String owner, MethodNode method) throws Exception {
        Frame<SourceValue>[] frames =
                new Analyzer<>(new SourceInterpreter()).analyze(owner, method);
        Set<String> passed = new HashSet<>();
        Set<String> fenced = new HashSet<>();
        boolean callsNative = false;
        for (int i = 0; i < frames.length; i++) {
            AbstractInsnNode insn = method.instructions.get(i);
            if (frames[i] == null) {
                continue;
            }
            if (insn instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD
                    && field.name.equals("_ptr") && !field.owner.equals(CLEANER)) {
                addOrigins(method, frames, i, passed);
            } else if (insn instanceof MethodInsnNode call && call.owner.startsWith(PREFIX)) {
                callsNative |= call.name.matches("_n[A-Z].*");
                if (call.name.equals("getPtr")) {
                    addOrigins(method, frames, i, passed);
                } else if (call.name.equals("reachabilityFence")) {
                    addOrigins(method, frames, i, fenced);
                }
            }
        }
        if (!callsNative || passed.isEmpty()) {
            return;
        }
        checked++;
        if (!passed.stream().allMatch(origin -> isFenced(origin, fenced))) {
            failures++;
            System.out.println(owner + "." + method.name + method.desc + " lacks a fence");
        }
    }

    /**
     * Adds where the topmost stack value at an instruction comes from: a local variable, or one
     * of its fields as in "0._text".
     */
    private static void addOrigins(MethodNode method, Frame<SourceValue>[] frames, int index,
            Set<String> origins) {
        Frame<SourceValue> frame = frames[index];
        addOrigins(method, frames, frame.getStack(frame.getStackSize() - 1), "", origins);
    }

    private static void addOrigins(MethodNode method, Frame<SourceValue>[] frames,
            SourceValue value, String fields, Set<String> origins) {
        for (AbstractInsnNode insn : value.insns) {
            Frame<SourceValue> before = frames[method.instructions.indexOf(insn)];
            int top = before.getStackSize() - 1;
            switch (insn.getOpcode()) {
                case Opcodes.ALOAD -> origins.add(((VarInsnNode) insn).var + fields);
                case Opcodes.GETFIELD -> addOrigins(method, frames, before.getStack(top),
                        "." + ((FieldInsnNode) insn).name + fields, origins);
                case Opcodes.CHECKCAST ->
                    addOrigins(method, frames, before.getStack(top), fields, origins);
                case Opcodes.AALOAD ->
                    addOrigins(method, frames, before.getStack(top - 1), fields, origins);
                default -> { }
            }
        }
    }

    /** A fence for an object also keeps the objects in its fields. */
    private static boolean isFenced(String origin, Set<String> fenced) {
        for (int end = origin.length(); end > 0; end = origin.lastIndexOf('.', end - 1)) {
            if (fenced.contains(origin.substring(0, end))) {
                return true;
            }
        }
        return false;
    }
}

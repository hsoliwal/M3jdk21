/*
 * Copyright (c) 2023, 2025, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.  Oracle designates this
 * particular file as subject to the "Classpath" exception as provided
 * by Oracle in the LICENSE file that accompanied this code.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

package com.sun.tools.javac.launcher;

import com.sun.tools.javac.resources.LauncherProperties.Errors;
import com.sun.tools.javac.util.JCDiagnostic;

import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

import jdk.internal.misc.MainMethodFinder;
import jdk.internal.misc.PreviewFeatures;
import jdk.internal.module.Modules;
import jdk.internal.misc.VM;

/**
 * Compiles a source file, and executes the main method it contains.
 *
 * <p><strong>This is NOT part of any supported API.
 * If you write code that depends on this, you do so at your own
 * risk.  This code and its internal interfaces are subject to change
 * or deletion without notice.</strong></p>
 */
public final class SourceLauncher {
    /**
     * Compiles a source file, and executes the main method it contains.
     *
     * <p>This is normally invoked from the Java launcher, either when
     * the {@code --source} option is used, or when the first argument
     * that is not part of a runtime option ends in {@code .java}.
     *
     * <p>The first entry in the {@code args} array is the source file
     * to be compiled and run; all subsequent entries are passed as
     * arguments to the main method of the first class found in the file.
     *
     * <p>A file that cannot be part of a multi-file program is compiled and
     * run alone by {@link Main}, as in JDK 21. Any other file is compiled
     * alone first; neighbouring files are used if it needs them.
     *
     * <p>If any problem occurs before executing the main class, it will
     * be reported to the standard error stream, and the JVM will be
     * terminated by calling {@code System.exit} with a non-zero return code.
     *
     * @param args the arguments
     * @throws Throwable if the main method throws an exception
     */
    public static void main(String... args) throws Throwable {
        try {
            var launcher = new SourceLauncher(System.err).checkSecurityManager();
            var program = launcher.findMultiFileProgram(args);
            if (program != null) {
                launcher.run(program, VM.getRuntimeArguments(), args);
                return;
            }
        } catch (Fault f) {
            System.err.println(f.getMessage());
            System.exit(1);
        } catch (InvocationTargetException e) {
            // leave VM to handle the stacktrace, in the standard manner
            throw e.getCause();
        }
        Main.main(args); // compile and run this file alone
    }

    /** Stream for reporting errors, such as compilation errors. */
    private final PrintWriter out;

    /**
     * Creates an instance of this class, providing a stream to which to report
     * any errors.
     *
     * @param out the stream
     */
    public SourceLauncher(PrintStream out) {
        this(new PrintWriter(new OutputStreamWriter(out), true));
    }

    /**
     * Creates an instance of this class, providing a stream to which to report
     * any errors.
     *
     * @param out the stream
     */
    public SourceLauncher(PrintWriter out) {
        this.out = out;
    }

    /**
     * Checks if a security manager is present and throws an exception if so.
     * @return this object
     * @throws Fault if a security manager is present
     */
    @SuppressWarnings("removal")
    private SourceLauncher checkSecurityManager() throws Fault {
        if (System.getSecurityManager() != null) {
            throw new Fault(Errors.SecurityManager);
        }
        return this;
    }

    /**
     * Compiles a source file, and executes the main method it contains.
     *
     * <p>The first entry in the {@code args} array is the source file
     * to be compiled and run; all subsequent entries are passed as
     * arguments to the main method of the first class found in the file.
     *
     * <p>Options for {@code javac} are obtained by filtering the runtime arguments.
     *
     * <p>If the main method throws an exception, it will be propagated in an
     * {@code InvocationTargetException}. In that case, the stack trace of the
     * target exception will be truncated such that the main method will be the
     * last entry on the stack. In other words, the stack frames leading up to the
     * invocation of the main method will be removed.
     *
     * @param runtimeArgs the runtime arguments
     * @param args the arguments
     * @throws Fault if a problem is detected before the main method can be executed
     * @throws InvocationTargetException if the main method throws an exception
     */
    public Result run(String[] runtimeArgs, String[] args) throws Fault, InvocationTargetException {
        return run(ProgramDescriptor.of(ProgramFileObject.of(getFile(args))), runtimeArgs, args);
    }

    private Result run(ProgramDescriptor program, String[] runtimeArgs, String[] args)
            throws Fault, InvocationTargetException {
        RelevantJavacOptions options = RelevantJavacOptions.of(program, runtimeArgs);
        MemoryContext context = new MemoryContext(out, program, options);
        List<String> names = context.compileProgram();

        String[] mainArgs = Arrays.copyOfRange(args, 1, args.length);
        var appClass = execute(names, mainArgs, context);

        return new Result(appClass, context.getNamesOfCompiledClasses());
    }

    /**
     * Returns the program that starts with the given file, or {@code null} if the
     * file is not laid out as part of a multi-file program: its directory does not
     * match its package, or it has no package and is next to a module declaration.
     *
     * @param args the arguments, starting with the file
     * @return the program, or {@code null} if the file has to run alone
     * @throws Fault if there is a problem reading the file
     */
    private ProgramDescriptor findMultiFileProgram(String[] args) throws Fault {
        ProgramFileObject file = ProgramFileObject.of(getFile(args));
        ProgramDescriptor program;
        try {
            program = ProgramDescriptor.of(file);
        } catch (Fault mismatch) {
            return null; // the directory does not match the package
        }
        return program.isModular() && program.packageName().isEmpty() ? null : program;
    }

    /**
     * Returns the path for the filename found in the first of an array of arguments.
     *
     * @param args the array
     * @return the path, as given in the array of args
     * @throws Fault if there is a problem determining the path, or if the file does not exist
     */
    private Path getFile(String[] args) throws Fault {
        if (args.length == 0) {
            // should not happen when invoked from launcher
            throw new Fault(Errors.NoArgs);
        }
        Path file;
        try {
            file = Paths.get(args[0]);
        } catch (InvalidPathException e) {
            throw new Fault(Errors.InvalidFilename(args[0]));
        }
        if (!Files.exists(file)) {
            // should not happen when invoked from launcher
            throw new Fault(Errors.FileNotFound(file));
        }
        return file;
    }

    private static Method findMainMethod(Class<?> type) {
        try {
            return MainMethodFinder.findMainMethod(type);
        } catch (NoSuchMethodException noMain) {
            return null;
        }
    }

    private static JCDiagnostic.Error mainMethodError(Class<?> type, Method method) {
        if (method == null) {
            return Errors.CantFindMainMethod(type.getName());
        }
        int modifiers = method.getModifiers();
        if (!PreviewFeatures.isEnabled() && (!Modifier.isStatic(modifiers) || !Modifier.isPublic(modifiers))) {
            return Errors.MainNotPublicStatic;
        }
        return method.getReturnType() == void.class ? null : Errors.MainNotVoid;
    }

    /**
     * Invokes the {@code main} method of a program class, using a class loader that
     * will load recently compiled classes from memory.
     *
     * @param topLevelClassNames the names of classes in the program compilation unit
     * @param mainArgs the arguments for the {@code main} method
     * @param context the context for the class to be executed
     * @throws Fault if there is a problem finding or invoking the {@code main} method
     * @throws InvocationTargetException if the {@code main} method throws an exception
     */
    private Class<?> execute(List<String> topLevelClassNames, String[] mainArgs, MemoryContext context)
            throws Fault, InvocationTargetException {
        System.setProperty("jdk.launcher.sourcefile", context.getSourceFileAsString());
        ClassLoader parentLoader = ClassLoader.getSystemClassLoader();

        // 1. Find a main method in the first class and if there is one - invoke it
        Class<?> mainClass;
        String firstClassName = topLevelClassNames.get(0);
        try {
            ClassLoader loader = context.newClassLoaderFor(parentLoader, firstClassName);
            mainClass = Class.forName(firstClassName, false, loader);
        } catch (ClassNotFoundException e) {
            throw new Fault(Errors.CantFindClass(firstClassName));
        }

        Method mainMethod = findMainMethod(mainClass);
        var mainError = mainMethodError(mainClass, mainMethod);
        if (mainError != null) {
            // 2. If the first class has no launchable main, try the class named by the file.
            var program = context.getProgramDescriptor();
            var fileName = program.fileObject().getFile().getFileName().toString();
            if (!fileName.endsWith(".java")) {
                throw new Fault(mainError);
            }
            var simpleName = fileName.substring(0, fileName.length() - ".java".length());
            var expectedName = program.packageName().map(pkg -> pkg + '.' + simpleName).orElse(simpleName);
            if (expectedName.equals(firstClassName)) {
                throw new Fault(mainError);
            }
            if (!topLevelClassNames.contains(expectedName)) {
                throw new Fault(mainMethod == null ? Errors.CantFindClass(expectedName) : mainError);
            }

            try {
                mainClass = Class.forName(expectedName, false, mainClass.getClassLoader());
            } catch (ClassNotFoundException ignore) {
                throw new Fault(Errors.CantFindClass(expectedName));
            }
            mainMethod = findMainMethod(mainClass);
            mainError = mainMethodError(mainClass, mainMethod);
            if (mainError != null) {
                throw new Fault(mainError);
            }
        }

        String mainClassName = mainClass.getName();
        boolean isStatic = Modifier.isStatic(mainMethod.getModifiers());

        // The selected class may inherit main from a different package.
        Class<?> declaringClass = mainMethod.getDeclaringClass();
        if (declaringClass.getModule().isNamed()) {
            Modules.addOpens(declaringClass.getModule(), declaringClass.getPackageName(), getClass().getModule());
        }
        Object instance = null;

        if (!isStatic) {
            Constructor<?> constructor;
            try {
                constructor = mainClass.getDeclaredConstructor();
            } catch (NoSuchMethodException e) {
                throw new Fault(Errors.CantFindConstructor(mainClassName));
            }

            try {
                if (Modifier.isPrivate(constructor.getModifiers())) {
                    throw new Fault(Errors.CantAccessConstructor(mainClassName));
                }
                constructor.setAccessible(true);
                instance = constructor.newInstance();
            } catch (InstantiationException | IllegalAccessException e) {
                throw new Fault(Errors.CantAccessConstructor(mainClassName));
            }
        }

        try {
            // Similar to sun.launcher.LauncherHelper#executeMainClass
            // but duplicated here to prevent additional launcher frames
            mainMethod.setAccessible(true);
            Object receiver = isStatic ? mainClass : instance;

            if (mainMethod.getParameterCount() == 0) {
                mainMethod.invoke(receiver);
            } else {
                mainMethod.invoke(receiver, (Object)mainArgs);
            }
        } catch (IllegalAccessException e) {
            throw new Fault(Errors.CantAccessMainMethod(mainClassName));
        } catch (InvocationTargetException exception) {
            // remove stack frames for source launcher
            StackTraceElement[] invocationElements = exception.getStackTrace();
            if (invocationElements == null) throw exception;
            Throwable cause = exception.getCause();
            if (cause == null) throw exception;
            StackTraceElement[] causeElements = cause.getStackTrace();
            if (causeElements == null) throw exception;
            int range = causeElements.length - invocationElements.length;
            if (range >= 0) {
                cause.setStackTrace(Arrays.copyOfRange(causeElements, 0, range));
            }
            throw exception;
        }

        return mainClass;
    }
}

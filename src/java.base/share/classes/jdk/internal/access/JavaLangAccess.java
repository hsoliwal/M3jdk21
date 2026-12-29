/*
 * Copyright (c) 2003, 2023, Oracle and/or its affiliates. All rights reserved.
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

package jdk.internal.access;

import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.module.ModuleDescriptor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.security.AccessControlContext;
import java.security.ProtectionDomain;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Stream;

import jdk.internal.javac.PreviewFeature;
import jdk.internal.misc.CarrierThreadLocal;
import jdk.internal.module.ServicesCatalog;
import jdk.internal.reflect.ConstantPool;
import jdk.internal.vm.Continuation;
import jdk.internal.vm.ContinuationScope;
import jdk.internal.vm.StackableScope;
import jdk.internal.vm.ThreadContainer;
import sun.reflect.annotation.AnnotationType;
import sun.nio.ch.Interruptible;

public interface JavaLangAccess {

    /** Primitive, invocation-owned token image of one M3-backed ASCII String. */
    record M3StringTokenSnapshot(byte[] packedAscii, int[] offsets, int[] lengths, int[] sequence) {
        public M3StringTokenSnapshot {
            packedAscii = java.util.Objects.requireNonNull(packedAscii, "packedAscii").clone();
            offsets = java.util.Objects.requireNonNull(offsets, "offsets").clone();
            lengths = java.util.Objects.requireNonNull(lengths, "lengths").clone();
            sequence = java.util.Objects.requireNonNull(sequence, "sequence").clone();
            if (offsets.length != lengths.length) {
                throw new IllegalArgumentException("token geometry");
            }
            for (int token = 0; token < offsets.length; token++) {
                java.util.Objects.checkFromIndexSize(
                        offsets[token], lengths[token], packedAscii.length);
                if (lengths[token] == 0) throw new IllegalArgumentException("empty token");
            }
            for (int token : sequence) java.util.Objects.checkIndex(token, offsets.length);
        }

        @Override public byte[] packedAscii() { return packedAscii.clone(); }
        @Override public int[] offsets() { return offsets.clone(); }
        @Override public int[] lengths() { return lengths.clone(); }
        @Override public int[] sequence() { return sequence.clone(); }
    }

    /**
     * Lane layout of {@link JavaLangAccess#stringM3LeafRanges(String, long[])}. Each leaf occupies
     * {@link #STRIDE} consecutive longs; no per-leaf object exists.
     *
     * <pre>
     *   lanes[STRIDE * i + ADDRESS]     ATOM leaf:   address of the leaf's first UTF-16 unit
     *                                   INLINE leaf: units 0..7, unit k in bits 8k..8k+7
     *   lanes[STRIDE * i + DESCRIPTOR]  bits  0..31  unit count (UTF-16 code units, at least 1)
     *                                   bits 32..39  bytes per unit: 1 (Latin-1) or 2 (UTF-16)
     *                                   bit  40      BIG_ENDIAN: set only for big-endian width 2
     *                                   bit  41      INLINE: the units are carried in the lanes
     *                                   bits 48..63  INLINE leaf: unit 8 + j in bits 48 + 8j..55 + 8j
     * </pre>
     *
     * <p>An INLINE leaf has width 1, at most {@link #INLINE_MAX_UNITS} units and no address.
     * An ATOM address has no alignment guarantee; native readers load bytes.</p>
     */
    //FLLDCIM: DOOP - leaf ranges as packed primitive lanes; constants are the C-kernel ABI
    final class M3StringLeafLanes {
        /** Result for a String without M3 storage (stock layout or storage not admitted). */
        public static final int NOT_M3 = -1;
        public static final int STRIDE = 2;
        public static final int ADDRESS = 0;
        public static final int DESCRIPTOR = 1;
        public static final long UNITS_MASK = 0xffff_ffffL;
        public static final int WIDTH_SHIFT = 32;
        public static final long WIDTH_MASK = 0xffL;
        public static final long BIG_ENDIAN = 1L << 40;
        public static final long INLINE = 1L << 41;
        public static final int INLINE_HEAD_UNITS = 8;
        public static final int INLINE_TAIL_SHIFT = 48;
        public static final int INLINE_MAX_UNITS = 10;

        private M3StringLeafLanes() {}
    }

    /**
     * Returns the list of {@code Method} objects for the declared public
     * methods of this class or interface that have the specified method name
     * and parameter types.
     */
    List<Method> getDeclaredPublicMethods(Class<?> klass, String name, Class<?>... parameterTypes);

    /**
     * Return the constant pool for a class.
     */
    ConstantPool getConstantPool(Class<?> klass);

    /**
     * Compare-And-Set the AnnotationType instance corresponding to this class.
     * (This method only applies to annotation types.)
     */
    boolean casAnnotationType(Class<?> klass, AnnotationType oldType, AnnotationType newType);

    /**
     * Get the AnnotationType instance corresponding to this class.
     * (This method only applies to annotation types.)
     */
    AnnotationType getAnnotationType(Class<?> klass);

    /**
     * Get the declared annotations for a given class, indexed by their types.
     */
    Map<Class<? extends Annotation>, Annotation> getDeclaredAnnotationMap(Class<?> klass);

    /**
     * Get the array of bytes that is the class-file representation
     * of this Class' annotations.
     */
    byte[] getRawClassAnnotations(Class<?> klass);

    /**
     * Get the array of bytes that is the class-file representation
     * of this Class' type annotations.
     */
    byte[] getRawClassTypeAnnotations(Class<?> klass);

    /**
     * Get the array of bytes that is the class-file representation
     * of this Executable's type annotations.
     */
    byte[] getRawExecutableTypeAnnotations(Executable executable);

    /**
     * Returns the elements of an enum class or null if the
     * Class object does not represent an enum type;
     * the result is uncloned, cached, and shared by all callers.
     */
    <E extends Enum<E>> E[] getEnumConstantsShared(Class<E> klass);

    /**
     * Set current thread's blocker field.
     */
    void blockedOn(Interruptible b);

    /**
     * Registers a shutdown hook.
     *
     * It is expected that this method with registerShutdownInProgress=true
     * is only used to register DeleteOnExitHook since the first file
     * may be added to the delete on exit list by the application shutdown
     * hooks.
     *
     * @param slot  the slot in the shutdown hook array, whose element
     *              will be invoked in order during shutdown
     * @param registerShutdownInProgress true to allow the hook
     *        to be registered even if the shutdown is in progress.
     * @param hook  the hook to be registered
     *
     * @throws IllegalStateException if shutdown is in progress and
     *         the slot is not valid to register.
     */
    void registerShutdownHook(int slot, boolean registerShutdownInProgress, Runnable hook);

    /**
     * Returns a new Thread with the given Runnable and an
     * inherited AccessControlContext.
     */
    Thread newThreadWithAcc(Runnable target, @SuppressWarnings("removal") AccessControlContext acc);

    /**
     * Invokes the finalize method of the given object.
     */
    void invokeFinalize(Object o) throws Throwable;

    /**
     * Returns the ConcurrentHashMap used as a storage for ClassLoaderValue(s)
     * associated with the given class loader, creating it if it doesn't already exist.
     */
    ConcurrentHashMap<?, ?> createOrGetClassLoaderValueMap(ClassLoader cl);

    /**
     * Defines a class with the given name to a class loader.
     */
    Class<?> defineClass(ClassLoader cl, String name, byte[] b, ProtectionDomain pd, String source);

    /**
     * Defines a class with the given name to a class loader with
     * the given flags and class data.
     *
     * @see java.lang.invoke.MethodHandles.Lookup#defineClass
     */
    Class<?> defineClass(ClassLoader cl, Class<?> lookup, String name, byte[] b, ProtectionDomain pd, boolean initialize, int flags, Object classData);

    /**
     * Returns a class loaded by the bootstrap class loader.
     */
    Class<?> findBootstrapClassOrNull(String name);

    /**
     * Define a Package of the given name and module by the given class loader.
     */
    Package definePackage(ClassLoader cl, String name, Module module);

    /**
     * Record the non-exported packages of the modules in the given layer
     */
    void addNonExportedPackages(ModuleLayer layer);

    /**
     * Invalidate package access cache
     */
    void invalidatePackageAccessCache();

    /**
     * Defines a new module to the Java virtual machine. The module
     * is defined to the given class loader.
     *
     * The URI is for information purposes only, it can be {@code null}.
     */
    Module defineModule(ClassLoader loader, ModuleDescriptor descriptor, URI uri);

    /**
     * Defines the unnamed module for the given class loader.
     */
    Module defineUnnamedModule(ClassLoader loader);

    /**
     * Updates the readability so that module m1 reads m2. The new read edge
     * does not result in a strong reference to m2 (m2 can be GC'ed).
     *
     * This method is the same as m1.addReads(m2) but without a permission check.
     */
    void addReads(Module m1, Module m2);

    /**
     * Updates module m to read all unnamed modules.
     */
    void addReadsAllUnnamed(Module m);

    /**
     * Updates module m1 to export a package unconditionally.
     */
    void addExports(Module m1, String pkg);

    /**
     * Updates module m1 to export a package to module m2. The export does
     * not result in a strong reference to m2 (m2 can be GC'ed).
     */
    void addExports(Module m1, String pkg, Module m2);

    /**
     * Updates a module m to export a package to all unnamed modules.
     */
    void addExportsToAllUnnamed(Module m, String pkg);

    /**
     * Updates module m1 to open a package to module m2. Opening the
     * package does not result in a strong reference to m2 (m2 can be GC'ed).
     */
    void addOpens(Module m1, String pkg, Module m2);

    /**
     * Updates module m to open a package to all unnamed modules.
     */
    void addOpensToAllUnnamed(Module m, String pkg);

    /**
     * Updates module m to open all packages in the given sets.
     */
    void addOpensToAllUnnamed(Module m, Set<String> concealedPkgs, Set<String> exportedPkgs);

    /**
     * Updates module m to use a service.
     */
    void addUses(Module m, Class<?> service);

    /**
     * Returns true if module m reflectively exports a package to other
     */
    boolean isReflectivelyExported(Module module, String pn, Module other);

    /**
     * Returns true if module m reflectively opens a package to other
     */
    boolean isReflectivelyOpened(Module module, String pn, Module other);

    /**
     * Updates module m to allow access to restricted methods.
     */
    Module addEnableNativeAccess(Module m);

    /**
     * Updates all unnamed modules to allow access to restricted methods.
     */
    void addEnableNativeAccessToAllUnnamed();

    /**
     * Ensure that the given module has native access. If not, warn or
     * throw exception depending on the configuration.
     */
    void ensureNativeAccess(Module m, Class<?> owner, String methodName);

    /**
     * Returns the ServicesCatalog for the given Layer.
     */
    ServicesCatalog getServicesCatalog(ModuleLayer layer);

    /**
     * Record that this layer has at least one module defined to the given
     * class loader.
     */
    void bindToLoader(ModuleLayer layer, ClassLoader loader);

    /**
     * Returns an ordered stream of layers. The first element is the
     * given layer, the remaining elements are its parents, in DFS order.
     */
    Stream<ModuleLayer> layers(ModuleLayer layer);

    /**
     * Returns a stream of the layers that have modules defined to the
     * given class loader.
     */
    Stream<ModuleLayer> layers(ClassLoader loader);

    /**
     * Count the number of leading positive bytes in the range.
     */
    int countPositives(byte[] ba, int off, int len);

    /**
     * Constructs a new {@code String} by decoding the specified subarray of
     * bytes using the specified {@linkplain java.nio.charset.Charset charset}.
     *
     * The caller of this method shall relinquish and transfer the ownership of
     * the byte array to the callee since the later will not make a copy.
     *
     * @param bytes the byte array source
     * @param cs the Charset
     * @return the newly created string
     * @throws CharacterCodingException for malformed or unmappable bytes
     */
    String newStringNoRepl(byte[] bytes, Charset cs) throws CharacterCodingException;

    /**
     * Encode the given string into a sequence of bytes using the specified Charset.
     *
     * This method avoids copying the String's internal representation if the input
     * is ASCII.
     *
     * This method throws CharacterCodingException instead of replacing when
     * malformed input or unmappable characters are encountered.
     *
     * @param s the string to encode
     * @param cs the charset
     * @return the encoded bytes
     * @throws CharacterCodingException for malformed input or unmappable characters
     */
    byte[] getBytesNoRepl(String s, Charset cs) throws CharacterCodingException;

    /**
     * Returns a new string by decoding from the given utf8 bytes array.
     *
     * @param off the index of the first byte to decode
     * @param len the number of bytes to decode
     * @return the newly created string
     * @throws IllegalArgumentException for malformed or unmappable bytes.
     */
    String newStringUTF8NoRepl(byte[] bytes, int off, int len);

    /**
     * Get the char at index in a byte[] in internal UTF-16 representation,
     * with no bounds checks.
     *
     * @param bytes the UTF-16 encoded bytes
     * @param index of the char to retrieve, 0 <= index < (bytes.length >> 1)
     * @return the char value
     */
    char getUTF16Char(byte[] bytes, int index);

    /**
     * Encode the given string into a sequence of bytes using utf8.
     *
     * @param s the string to encode
     * @return the encoded bytes in utf8
     * @throws IllegalArgumentException for malformed surrogates
     */
    byte[] getBytesUTF8NoRepl(String s);

    /**
     * Inflated copy from byte[] to char[], as defined by StringLatin1.inflate
     */
    void inflateBytesToChars(byte[] src, int srcOff, char[] dst, int dstOff, int len);

    /**
     * Decodes ASCII from the source byte array into the destination
     * char array.
     *
     * @return the number of bytes successfully decoded, at most len
     */
    int decodeASCII(byte[] src, int srcOff, char[] dst, int dstOff, int len);

    /**
     * Returns the initial `System.in` to determine if it is replaced
     * with `System.setIn(newIn)` method
     */
    InputStream initialSystemIn();

    /**
     * Encodes ASCII codepoints as possible from the source array into
     * the destination byte array, assuming that the encoding is ASCII
     * compatible
     *
     * @return the number of bytes successfully encoded, or 0 if none
     */
    int encodeASCII(char[] src, int srcOff, byte[] dst, int dstOff, int len);

    /**
     * Set the cause of Throwable
     * @param cause set t's cause to new value
     */
    void setCause(Throwable t, Throwable cause);

    /**
     * Get protection domain of the given Class
     */
    ProtectionDomain protectionDomain(Class<?> c);

    /**
     * Get a method handle of string concat helper method
     */
    MethodHandle stringConcatHelper(String name, MethodType methodType);

    /**
     * Get the string concat initial coder
     */
    long stringConcatInitialCoder();

    /**
     * Update lengthCoder for constant
     */
    long stringConcatMix(long lengthCoder, String constant);

    /**
     * Returns true when ordinary String concatenation should preserve M3
     * segmented storage rather than eagerly materializing one byte array.
     */
    boolean stringConcatUsesM3Storage();

    /**
     * Returns a thread-confined logical UTF-16 cursor for an already-admitted
     * M3 String, or null for a flat String. The cursor retains its canonical
     * owner and never copies text or triggers storage admission.
     */
    default java.util.function.IntUnaryOperator stringCodeUnitCursor(String text) {
        return null;
    }

    /**
     * Return immutable, already-prepared M3 String trigram candidate facts, or null.
     * Lookup never admits storage or prepares facts. Absence proves nothing.
     */
    default java.util.function.LongPredicate stringM3TrigramFacts(String text) {
        return null;
    }

    /**
     * Return the exact whole-String trigram facts that an M3-backed String's canonical owner
     * shares among its searches, or null (A18). Unlike {@link #stringM3TrigramFacts}, which only
     * looks up, this request may build them: inside the precompute's size band, a String's first
     * request registers it and a repeated request builds the facts once per canonical owner.
     * Null for a flat String, a length outside the band, a first request or unavailable facts;
     * the caller then keeps its exact path. Absence of a trigram proves absence; presence is
     * never a match proof.
     */
    default jdk.internal.mindex.M3TQ.Facts m3TrigramFacts(String text) {
        return null;
    }

    /**
     * Fixed-size scalar facts of one exact visible range of an M3-backed String, copied from
     * the canonical owner's precompute (L6). Signals and hashes are candidate filters only;
     * exact String operations remain the semantic authority. No text, owner or array is
     * retained, so a snapshot never extends the lifetime of canonical storage. Trim and strip
     * bounds are half-open; a non-empty range made only of trimmed (or stripped) units reports
     * start == utf16Length and end == 0, and an empty range reports zeros.
     */
    record M3StringFactsSnapshot(
            int utf16Length,
            int utf8Length,
            int modifiedUtf8Length,
            int codePointCount,
            int unpairedSurrogateCount,
            int javaHash,
            int hash31Power,
            long bitSignal64,
            boolean ascii,
            boolean latin1,
            int asciiUpperHash,
            int asciiLowerHash,
            int asciiTitleHash,
            long prefix4,
            long suffix4,
            long bigramSignal64,
            long trigramSignal64,
            int trimStart,
            int trimEnd,
            int stripStart,
            int stripEnd,
            long ownerStructuralHash64,
            long coordinate) { }

    /**
     * Returns the facts of the whole String, or null when the String has no M3 storage; a null
     * result is therefore also the storage test (L6). This may prepare the canonical owner's
     * fixed-size facts once; it never admits storage or copies text.
     *
     * @throws NullPointerException if {@code text} is null
     */
    default M3StringFactsSnapshot stringM3Facts(String text) {
        java.util.Objects.requireNonNull(text, "text");
        return null;
    }

    /**
     * Returns the facts of the exact half-open UTF-16 range, or null when the String has no M3
     * storage (L6). Bounds are checked exactly like String range operations, before storage is
     * consulted.
     *
     * @throws NullPointerException if {@code text} is null
     * @throws IndexOutOfBoundsException if the range is not inside {@code text}
     */
    default M3StringFactsSnapshot stringM3Facts(String text, int beginIndex, int endIndex) {
        java.util.Objects.requireNonNull(text, "text");
        java.util.Objects.checkFromToIndex(beginIndex, endIndex, text.length());
        return null;
    }

    /**
     * Returns a bounded token image over canonical M3 scalar ranges, or null when the String is
     * not M3-backed, contains non-ASCII text, or exceeds the caller's resource budget.
     */
    M3StringTokenSnapshot m3StringAsciiTokens(
            String value, int maxSequence, int maxVocabulary,
            int maxTokenLength, int maxPackedBytes);

    /**
     * Writes the leaf ranges of an M3-backed String into caller-owned primitive lanes, in the
     * layout of {@link M3StringLeafLanes}.
     *
     * <p>Leaves are the scalar owner ranges of the String's canonical M3 DAG in logical order:
     * tuple nodes are flattened left to right and adjacent ranges of one owner are coalesced.
     * An ATOM leaf reports the address of its first visible unit (owner address plus start times
     * width), its unit count, width and byte order. An IMMEDIATE owner has no native payload; its
     * leaf is INLINE and carries its decoded Latin-1 units in the lanes themselves.</p>
     *
     * <p>Returns {@link M3StringLeafLanes#NOT_M3} when the String has no M3 storage, and otherwise
     * the total leaf count {@code n} ({@code 0} for empty text). Only the first
     * {@code min(n, lanes.length / STRIDE)} leaves are written and no other element is touched;
     * a caller whose lanes were too small retries with {@code STRIDE * n} longs. The call never
     * admits storage, copies text or allocates per leaf.</p>
     *
     * <p>Lifetime: an address is valid only while {@code text} is strongly reachable. The caller
     * keeps {@code text} reachable for as long as it uses any returned address, for example with
     * {@link java.lang.ref.Reference#reachabilityFence(Object)} after the last native read.
     * Addresses are read-only: they name shared canonical storage (mapped lexicon pages or
     * interned VM-local blocks), and a write is undefined behavior that may fault or corrupt
     * every String sharing that owner.</p>
     *
     * @param text  the String whose M3 leaves are reported
     * @param lanes caller-owned output lanes
     * @return the total leaf count, or {@link M3StringLeafLanes#NOT_M3}
     * @throws NullPointerException if {@code text} or {@code lanes} is null
     */
    int stringM3LeafRanges(String text, long[] lanes);

   /**
    * Get the coder for the supplied character.
    */
   @PreviewFeature(feature=PreviewFeature.Feature.STRING_TEMPLATES)
   long stringConcatCoder(char value);

   /**
    * Update lengthCoder for StringBuilder.
    */
   @PreviewFeature(feature=PreviewFeature.Feature.STRING_TEMPLATES)
   long stringBuilderConcatMix(long lengthCoder, StringBuilder sb);

    /**
     * Prepend StringBuilder content.
     */
    @PreviewFeature(feature=PreviewFeature.Feature.STRING_TEMPLATES)
   long stringBuilderConcatPrepend(long lengthCoder, byte[] buf, StringBuilder sb);

    /**
     * Join strings
     */
    String join(String prefix, String suffix, String delimiter, String[] elements, int size);

    /*
     * Get the class data associated with the given class.
     * @param c the class
     * @see java.lang.invoke.MethodHandles.Lookup#defineHiddenClass(byte[], boolean, MethodHandles.Lookup.ClassOption...)
     */
    Object classData(Class<?> c);

    long findNative(ClassLoader loader, String entry);

    /**
     * Direct access to Shutdown.exit to avoid security manager checks
     * @param statusCode the status code
     */
    void exit(int statusCode);

    /**
     * Returns an array of all platform threads.
     */
    Thread[] getAllThreads();

    /**
     * Returns the ThreadContainer for a thread, may be null.
     */
    ThreadContainer threadContainer(Thread thread);

    /**
     * Starts a thread in the given ThreadContainer.
     */
    void start(Thread thread, ThreadContainer container);

    /**
     * Returns the top of the given thread's stackable scope stack.
     */
    StackableScope headStackableScope(Thread thread);

    /**
     * Sets the top of the current thread's stackable scope stack.
     */
    void setHeadStackableScope(StackableScope scope);

    /**
     * Returns the Thread object for the current platform thread. If the
     * current thread is a virtual thread then this method returns the carrier.
     */
    Thread currentCarrierThread();

    /**
     * Executes the given value returning task on the current carrier thread.
     */
    <V> V executeOnCarrierThread(Callable<V> task) throws Exception;

    /**
     * Returns the value of the current carrier thread's copy of a thread-local.
     */
    <T> T getCarrierThreadLocal(CarrierThreadLocal<T> local);

    /**
     * Sets the value of the current carrier thread's copy of a thread-local.
     */
    <T> void setCarrierThreadLocal(CarrierThreadLocal<T> local, T value);

    /**
     * Removes the value of the current carrier thread's copy of a thread-local.
     */
    void removeCarrierThreadLocal(CarrierThreadLocal<?> local);

    /**
     * Returns {@code true} if there is a value in the current carrier thread's copy of
     * thread-local, even if that values is {@code null}.
     */
    boolean isCarrierThreadLocalPresent(CarrierThreadLocal<?> local);

    /**
     * Returns the current thread's scoped values cache
     */
    Object[] scopedValueCache();

    /**
     * Sets the current thread's scoped values cache
     */
    void setScopedValueCache(Object[] cache);

    /**
     * Return the current thread's scoped value bindings.
     */
    Object scopedValueBindings();

    /**
     * Returns the innermost mounted continuation
     */
    Continuation getContinuation(Thread thread);

    /**
     * Sets the innermost mounted continuation
     */
    void setContinuation(Thread thread, Continuation continuation);

    /**
     * The ContinuationScope of virtual thread continuations
     */
    ContinuationScope virtualThreadContinuationScope();

    /**
     * Parks the current virtual thread.
     * @throws WrongThreadException if the current thread is not a virtual thread
     */
    void parkVirtualThread();

    /**
     * Parks the current virtual thread for up to the given waiting time.
     * @param nanos the maximum number of nanoseconds to wait
     * @throws WrongThreadException if the current thread is not a virtual thread
     */
    void parkVirtualThread(long nanos);

    /**
     * Re-enables a virtual thread for scheduling. If the thread was parked then
     * it will be unblocked, otherwise its next attempt to park will not block
     * @param thread the virtual thread to unpark
     * @throws IllegalArgumentException if the thread is not a virtual thread
     * @throws RejectedExecutionException if the scheduler cannot accept a task
     */
    void unparkVirtualThread(Thread thread);

    /**
     * Creates a new StackWalker
     */
    StackWalker newStackWalkerInstance(Set<StackWalker.Option> options,
                                       ContinuationScope contScope,
                                       Continuation continuation);
    /**
     * Returns '<loader-name>' @<id> if classloader has a name
     * explicitly set otherwise <qualified-class-name> @<id>
     */
    String getLoaderNameID(ClassLoader loader);

    /**
     * Is a security manager already set or allowed to be set
     * (using -Djava.security.manager=allow)?
     */
    boolean allowSecurityManager();
}

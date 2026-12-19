/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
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
 */

/*
 * @test
 * @summary Matcher's literal-absence gate shares the subject's own exact trigram facts (A18):
 *          over an M3-backed subject inside the 256..32768-unit band, a repeated whole-subject
 *          match builds the per-owner facts once in the search precompute and every later matcher
 *          and JavaLangAccess.m3TrigramFacts return that same instance; flat subjects, a first use
 *          and sizes outside the band have none; find, matches, regions and reset agree with the
 *          flat String throughout; a matcher keeps the shared instance as its whole-region facts
 *          when they admit the literal and keeps no facts of its own when they reject it.
 *          The cache check is structural (the owner's slot and the matcher's slot), not timing.
 *          Without M3 String storage String.m3() is null, so the same subjects have no owner
 *          facts and every matcher keeps agreeing with the flat String.
 * @modules java.base/java.lang:+open
 *          java.base/java.util.regex:+open
 *          java.base/jdk.internal.access
 *          java.base/jdk.internal.misc
 * @run main M3RegexOwnerFactsTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3RegexOwnerFactsTest
 */

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jdk.internal.access.JavaLangAccess;
import jdk.internal.access.SharedSecrets;
import jdk.internal.misc.Unsafe;

public class M3RegexOwnerFactsTest {
    private static final Unsafe UNSAFE = Unsafe.getUnsafe();
    private static final JavaLangAccess JLA = SharedSecrets.getJavaLangAccess();
    // Units the corpus never contains: an absent literal with real trigram constraints.
    private static final String ABSENT = "\u2603\u2604\u2605\u2606";
    private static long checks;
    // -XX:+UseM3StringStorage. Off, String.m3() is null: no String has M3 storage or owner facts.
    private static boolean storageOn;
    private static Method internChars, concat, slice, owner, coordinate;
    private static long valueOffset, coderOffset, m3Offset;
    private static AtomicReferenceArray<?> sourceCache;
    private static Field entryOwner, entryCoordinate, entryLength, entryFacts, matcherFacts;

    public static void main(String[] args) throws Exception {
        bind();
        Random random = new Random(0x4f574e4552L);
        // Flat oracles are physically flat: with M3 storage on, a built String can carry storage.
        check(JLA.m3TrigramFacts(shaped(spell(random, 4096), null)) == null,
                "flat subject has no owner facts");
        for (int length : new int[] {256, 900, 4097, 32768}) {
            String text = shaped(spell(random, length), null);
            for (int shape = 0; shape < 3; shape++) {
                Object storage = shape == 0 ? atom(text) : shape == 1 ? tupleOf(text, random, 3)
                        : slice.invoke(atom("<<" + text + ">>"), 2, 2 + length);
                inBand(text, shaped(text, storage), storage, random);
            }
        }
        for (int length : new int[] {0, 3, 255, 32769, 40000}) {
            String text = shaped(spell(random, length), null);
            String m3 = shaped(text, length == 0 ? atom(text) : tupleOf(text, random, 2));
            for (int use = 0; use < 3; use++) {
                check(JLA.m3TrigramFacts(m3) == null, "no owner facts outside the band " + length);
                agree(Pattern.compile(Pattern.quote(ABSENT)), text, m3, "outside band " + length);
            }
        }
        System.out.println("M3RegexOwnerFactsTest checks=" + checks);
    }

    private static void inBand(String flat, String m3, Object storage, Random random)
            throws Exception {
        String label = flat.length() + " units";
        Pattern absent = Pattern.compile(Pattern.quote(ABSENT));
        // The first whole-subject use registers the owner without facts; the second builds them.
        agree(absent, flat, m3, label + " first use");
        agree(absent, flat, m3, label + " repeated use");
        if (storageOn) {
            sharedFacts(flat, m3, storage, absent, label, random);
        } else {
            // Without the flag String.m3() is null: repeated whole-subject use builds no facts.
            check(slotFacts(storage) == null && JLA.m3TrigramFacts(m3) == null,
                    label + ": owner facts without M3 String storage");
            agree(absent, flat, m3, label + " without owner facts");
            check(!absent.matcher(m3).find(), label + " fresh matcher");
        }
        int at = random.nextInt(flat.length() - 8);
        for (int needle = 1; needle <= 8; needle++) {
            agree(Pattern.compile(Pattern.quote(flat.substring(at, at + needle))), flat, m3,
                    label + " present " + needle);
        }
        agree(Pattern.compile("(?:" + Pattern.quote(ABSENT) + ")|"
                + Pattern.quote(flat.substring(at, at + 3))),
                flat, m3, label + " alternation");
        int begin = 1 + random.nextInt(flat.length() / 2), end = flat.length() - 1;
        check(findAll(absent.matcher(flat).region(begin, end))
                .equals(findAll(absent.matcher(m3).region(begin, end))),
                label + " region");
        Pattern present = Pattern.compile(Pattern.quote(flat.substring(begin, begin + 3)));
        check(findAll(present.matcher(flat).region(begin, end))
                .equals(findAll(present.matcher(m3).region(begin, end))),
                label + " present region");
        Matcher reused = absent.matcher(m3);
        check(!reused.find(), label + " reused find");
        String other = shaped(spell(random, 300), null);
        check(findAll(reused.reset(other)).equals(findAll(absent.matcher(other))),
                label + " reset(flat)");
        check(findAll(reused.reset(m3)).equals(findAll(absent.matcher(flat))),
                label + " reset(back)");
    }

    /** With M3 String storage: the owner's shared facts, as every matcher must reuse them. */
    private static void sharedFacts(String flat, String m3, Object storage, Pattern absent,
            String label, Random random) throws Exception {
        Object facts = slotFacts(storage);
        check(facts != null, label + ": repeated whole-subject matching left no per-owner facts");
        check(JLA.m3TrigramFacts(m3) == facts, label
                + ": JavaLangAccess does not share the owner's facts");
        check(JLA.m3TrigramFacts(m3) == facts, label + ": the owner's facts were rebuilt");
        agree(absent, flat, m3, label + " served by the owner's facts");
        check(slotFacts(storage) == facts, label + ": a later matcher rebuilt the owner's facts");
        Matcher fresh = absent.matcher(m3);
        check(!fresh.find(), label + " fresh matcher");
        check(matcherFacts.get(fresh) == null, label
                + ": a shared rejection left per-matcher facts");
        int probe = random.nextInt(flat.length() - 3);
        Pattern admitted = Pattern.compile(Pattern.quote(flat.substring(probe, probe + 3)));
        Matcher sharing = admitted.matcher(m3);
        check(sharing.find() && sharing.start() == flat.indexOf(flat.substring(probe, probe + 3)),
                label + " admitted find");
        check(matcherFacts.get(sharing) == facts, label
                + ": the matcher built its own facts instead of sharing");
        check(sharing.find(0) && matcherFacts.get(sharing) == facts,
                label + ": find(0) left the shared facts");
    }

    private static void agree(Pattern pattern, String flat, String m3, String label) {
        check(findAll(pattern.matcher(flat)).equals(findAll(pattern.matcher(m3))), "find " + label);
        check(pattern.matcher(flat).matches() == pattern.matcher(m3).matches(), "matches " + label);
        check(pattern.matcher(flat).lookingAt() == pattern.matcher(m3).lookingAt(),
                "lookingAt " + label);
        Matcher a = pattern.matcher(flat), b = pattern.matcher(m3);
        check(a.find() == b.find() && a.hitEnd() == b.hitEnd(), "hitEnd " + label);
    }

    /** The facts of the source-cache slot holding exactly this storage's owner and coordinate. */
    private static Object slotFacts(Object storage) throws Exception {
        Object own = owner.invoke(storage);
        long at = (long) coordinate.invoke(storage);
        Object found = null;
        for (int i = 0; i < sourceCache.length(); i++) {
            Object entry = sourceCache.get(i);
            if (entry != null && ((WeakReference<?>) entryOwner.get(entry)).get() == own
                    && entryCoordinate.getLong(entry) == at) {
                check(found == null, "one slot per owner coordinate");
                found = entryFacts.get(entry);
            }
        }
        return found;
    }

    private static List<Integer> findAll(Matcher matcher) {
        List<Integer> out = new ArrayList<>();
        while (matcher.find()) {
            out.add(matcher.start());
            out.add(matcher.end());
            if (out.size() > 20_000) break;
        }
        return out;
    }

    private static void bind() throws Exception {
        Class<?> pool = Class.forName("java.lang.M3StringPool");
        Class<?> m3 = Class.forName("java.lang.M3String");
        internChars = accessible(pool.getDeclaredMethod("internChars", char[].class, int.class,
                int.class));
        concat = accessible(m3.getDeclaredMethod("concat", m3));
        slice = accessible(m3.getDeclaredMethod("slice", int.class, int.class));
        owner = accessible(m3.getDeclaredMethod("owner"));
        coordinate = accessible(m3.getDeclaredMethod("coordinate"));
        valueOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("value"));
        coderOffset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("coder"));
        m3Offset = UNSAFE.objectFieldOffset(String.class.getDeclaredField("m3"));
        storageOn = (boolean) accessible(String.class.getDeclaredMethod("m3StorageRequested"))
                .invoke(null);
        Class<?> precompute = Class.forName("java.lang.M3StringSearchPrecompute");
        Field cache = precompute.getDeclaredField("SOURCE_CACHE");
        cache.setAccessible(true);
        sourceCache = (AtomicReferenceArray<?>) cache.get(null);
        Class<?> entry = Class.forName("java.lang.M3StringSearchPrecompute$SourceEntry");
        entryOwner = field(entry, "owner");
        entryCoordinate = field(entry, "coordinate");
        entryLength = field(entry, "utf16Length");
        entryFacts = field(entry, "facts");
        matcherFacts = field(Matcher.class, "m3TqFacts");
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static String spell(Random random, int length) {
        StringBuilder out = new StringBuilder(length);
        while (out.length() < length) {
            int pick = random.nextInt(16);
            if (pick < 10) out.append((char) ('a' + random.nextInt(3)));
            else if (pick < 13) out.append((char) ('a' + random.nextInt(26)));
            else if (pick < 15) out.append((char) ('0' + random.nextInt(10)));
            else out.append(random.nextBoolean() ? '\n' : (char) (0x100 + random.nextInt(0x400)));
        }
        return out.toString();
    }

    private static Object atom(String text) throws Exception {
        char[] chars = text.toCharArray();
        return internChars.invoke(null, chars, 0, chars.length);
    }

    private static Object tupleOf(String text, Random random, int depth) throws Exception {
        if (depth == 0 || text.length() < 2) return atom(text);
        int cut = 1 + random.nextInt(text.length() - 1);
        return concat.invoke(tupleOf(text.substring(0, cut), random, depth - 1),
                tupleOf(text.substring(cut), random, depth - 1));
    }

    private static String shaped(String flat, Object storage) throws Exception {
        String out = (String) UNSAFE.allocateInstance(String.class);
        UNSAFE.putReference(out, valueOffset, UNSAFE.getReference(flat, valueOffset));
        UNSAFE.putByte(out, coderOffset, UNSAFE.getByte(flat, coderOffset));
        UNSAFE.putReference(out, m3Offset, storage);
        return out;
    }

    private static Method accessible(Method method) {
        method.setAccessible(true);
        return method;
    }

    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
}

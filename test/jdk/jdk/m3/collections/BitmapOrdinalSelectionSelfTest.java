/*******************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/
package jdk.m3.collections;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.function.LongPredicate;

/** Independent occurrence/stability oracle and hostile BitSet snapshot-admission witnesses. */
public final class BitmapOrdinalSelectionSelfTest {
    private static final long SEED = 0x4d334249544f5244L;
    private static long checks;
    private static final StringBuilder TAPE = new StringBuilder();

    private BitmapOrdinalSelectionSelfTest() { }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    private static BitSet bits(int... positions) {
        BitSet result = new BitSet();
        for (int position : positions) result.set(position);
        return result;
    }

    private static void expected(LongIndexProjection image, List<Integer> ids, long[] values) {
        check(image.size() == ids.size(), "selected occurrence count");
        int[] physical = image.physicalIndices();
        long[] materialized = image.toArray();
        check(physical.length == ids.size() && materialized.length == ids.size(), "materialization size");
        for (int i = 0; i < ids.size(); i++) {
            check(physical[i] == ids.get(i), "physical occurrence identity");
            check(image.physicalIndex(i) == ids.get(i), "indexed physical identity");
            check(image.get(i) == values[ids.get(i)], "indexed value");
            check(materialized[i] == values[ids.get(i)], "materialized value");
        }
    }

    private static List<Integer> selected(List<Integer> ids, BitSet bits) {
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) if (bits.get(i)) result.add(ids.get(i));
        return result;
    }

    private static List<Integer> sort(List<Integer> ids, long[] values, boolean descending) {
        List<Integer> result = new ArrayList<>(ids);
        Comparator<Integer> comparator = Comparator.comparingLong(i -> values[i]);
        result.sort(descending ? comparator.reversed() : comparator);
        return result;
    }

    private static void randomized() {
        Random random = new Random(SEED);
        for (int trial = 0; trial < 512; trial++) {
            long[] values = new long[random.nextInt(129)];
            List<Integer> ids = new ArrayList<>();
            for (int i = 0; i < values.length; i++) {
                values[i] = switch (i % 17) {
                    case 0 -> Long.MIN_VALUE;
                    case 1 -> Long.MAX_VALUE;
                    default -> random.nextInt(11) - 5L;
                };
                ids.add(i);
            }
            LongIndexProjection view = LongIndexProjection.snapshot(values);
            for (int pass = 0; pass < 6; pass++) {
                boolean descending = ((trial + pass) & 1) != 0;
                view = descending ? view.sortedDescending() : view.sortedAscending();
                ids = sort(ids, values, descending);
                expected(view, ids, values);
                int from = random.nextInt(ids.size() + 1);
                int count = random.nextInt(ids.size() - from + 1);
                view = view.slice(from, count);
                ids = new ArrayList<>(ids.subList(from, from + count));
                BitSet first = new BitSet(), second = new BitSet();
                for (int i = 0; i < ids.size(); i++) {
                    if (random.nextBoolean()) first.set(i);
                    if (random.nextBoolean()) second.set(i);
                }
                LongBitmapFilterPlan a = LongBitmapFilterPlan.fromBits(view, first);
                LongBitmapFilterPlan b = LongBitmapFilterPlan.fromBits(view, second);
                expected(a.projection(), selected(ids, first), values);
                check(a.projection() == a.projection(), "memoized projection identity");
                BitSet[] reference = {(BitSet) first.clone(), (BitSet) first.clone(),
                        (BitSet) first.clone(), (BitSet) first.clone(), (BitSet) first.clone()};
                reference[0].and(second);
                reference[1].or(second);
                reference[2].xor(second);
                reference[3].andNot(second);
                reference[4].flip(0, ids.size());
                LongBitmapFilterPlan[] plans = {a.and(b), a.or(b), a.xor(b), a.minus(b), a.not()};
                for (int operation = 0; operation < plans.length; operation++) {
                    expected(plans[operation].projection(), selected(ids, reference[operation]), values);
                    check(plans[operation].size() == reference[operation].cardinality(), "cached cardinality");
                }
                int[] callbacks = {0};
                LongBitmapFilterPlan refined = a.refine(value -> {
                    callbacks[0]++;
                    return value >= 0;
                });
                check(callbacks[0] == first.cardinality(), "refine evaluates selected occurrences once");
                List<Integer> refinedIds = selected(ids, first);
                refinedIds.removeIf(id -> values[id] < 0);
                expected(refined.projection(), refinedIds, values);
                expected(a.sortedAscending(), sort(selected(ids, first), values, false), values);
                expected(a.sortedDescending(), sort(selected(ids, first), values, true), values);
                List<Integer> retainedIds = selected(ids, first);
                BitSet retainedBits = (BitSet) first.clone();
                first.flip(0, ids.size());
                expected(a.projection(), retainedIds, values);
                check(a.bitsCopy().equals(retainedBits), "caller mutation leaves captured bits unchanged");
                BitSet escaped = a.bitsCopy();
                escaped.flip(0, ids.size());
                expected(a.projection(), retainedIds, values);
                check(a.bitsCopy().equals(retainedBits), "export mutation leaves captured bits unchanged");
                view = plans[1].projection();
                ids = selected(ids, reference[1]);
            }
        }
    }

    /** Caller-controlled virtual methods must not participate in raw-bit snapshot admission. */
    private static final class CloneSource extends BitSet {
        private static final long serialVersionUID = 1L;
        private final BitSet replacement;
        private final String name;

        CloneSource(String name, BitSet stored, BitSet replacement) {
            super.or(stored);
            this.name = name;
            this.replacement = replacement;
        }

        @Override public Object clone() {
            TAPE.append(name).append(".clone;");
            return replacement;
        }

        @Override public int length() {
            TAPE.append(name).append(".length;");
            return super.length();
        }

        @Override public int cardinality() {
            TAPE.append(name).append(".cardinality;");
            return super.cardinality();
        }

        @Override public int nextSetBit(int fromIndex) {
            TAPE.append(name).append(".next(").append(fromIndex).append(");");
            return super.nextSetBit(fromIndex);
        }
    }

    private static LongIndexProjection domain() {
        return LongIndexProjection.snapshot(new long[] {9, 1, 7, 1, 5, 3, 5, 2})
                .sortedAscending().slice(1, 4);
    }

    /** Verify all selection surfaces against frozen caller-independent logical ordinals. */
    private static void sameCapturedSelection(LongIndexProjection source,
            LongBitmapFilterPlan plan, BitSet captured, String label) {
        List<Integer> expected = new ArrayList<>();
        List<Long> values = new ArrayList<>();
        for (int i = 0; i < source.size(); i++) {
            check(plan.includesOrdinal(i) == captured.get(i), label + " ordinal membership");
            if (captured.get(i)) {
                expected.add(source.physicalIndex(i));
                values.add(source.get(i));
            }
        }
        check(plan.size() == expected.size(), label + " captured cardinality");
        check(plan.bitsCopy().equals(captured), label + " captured bit words");
        int[] actual = plan.projection().physicalIndices();
        long[] materialized = plan.toArray();
        check(actual.length == expected.size(), label + " projection cardinality");
        check(materialized.length == expected.size(), label + " materialized cardinality");
        for (int i = 0; i < actual.length; i++) {
            check(actual[i] == expected.get(i), label + " identity");
            check(plan.physicalIndex(i) == expected.get(i), label + " indexed identity");
            check(materialized[i] == values.get(i), label + " materialized value");
            check(plan.get(i) == values.get(i), label + " indexed value");
        }
        TAPE.append(label).append('=').append(Arrays.toString(actual)).append(';');
    }

    private static LongBitmapFilterPlan capture(LongIndexProjection source,
            CloneSource input, String label) {
        int before = TAPE.length();
        LongBitmapFilterPlan plan = LongBitmapFilterPlan.fromBits(source, input);
        check(TAPE.length() == before, label + " admission must not call virtual bitmap methods");
        return plan;
    }

    private static void outOfRange(LongIndexProjection source, CloneSource input, String label) {
        int before = TAPE.length();
        try {
            LongBitmapFilterPlan.fromBits(source, input);
            throw new AssertionError(label + " must reject actual out-of-range bits during admission");
        } catch (IndexOutOfBoundsException expected) {
            check(TAPE.length() == before, label + " refusal must not call virtual bitmap methods");
            TAPE.append(label).append('!').append(expected.getClass().getName()).append(';');
            check(true, label);
        }
    }

    private static LongBitmapFilterPlan combine(LongBitmapFilterPlan left,
            LongBitmapFilterPlan right, int operation) {
        return switch (operation) {
            case 0 -> left.and(right);
            case 1 -> left.or(right);
            case 2 -> left.xor(right);
            case 3 -> left.minus(right);
            case 4 -> left.not();
            case 5 -> left.refine(value -> value > 1);
            default -> throw new AssertionError();
        };
    }

    private static void hostileOrigins() {
        LongIndexProjection source = domain();
        BitSet external = bits(1, 3);
        CloneSource input = new CloneSource("direct", bits(0, 2), external);
        LongBitmapFilterPlan direct = capture(source, input, "direct");
        // Mutate both external objects before any projection can hide an alias in its cache.
        input.clear();
        external.set(6);
        sameCapturedSelection(source, direct, bits(0, 2), "direct-after-mutation");
        BitSet export = direct.bitsCopy();
        export.clear();
        sameCapturedSelection(source, direct, bits(0, 2), "direct-after-export-mutation");

        BitSet[] forward = {bits(2), bits(0, 1, 2), bits(0, 1), bits(0), bits(1, 3), bits(2)};
        BitSet[] reverse = {bits(2), bits(0, 1, 2), bits(0, 1), bits(1), bits(0, 3), bits(1, 2)};
        for (int operation = 0; operation < 6; operation++) {
            BitSet escapedLeft = bits(1, 3), escapedRight = bits(0, 3);
            CloneSource leftInput = new CloneSource("left" + operation, bits(0, 2), escapedLeft);
            CloneSource rightInput = new CloneSource("right" + operation, bits(1, 2), escapedRight);
            LongBitmapFilterPlan left = capture(source, leftInput, "left" + operation);
            LongBitmapFilterPlan right = capture(source, rightInput, "right" + operation);
            int before = TAPE.length();
            LongBitmapFilterPlan result = combine(left, right, operation);
            LongBitmapFilterPlan reversed = combine(right, left, operation);
            check(TAPE.length() == before, "algebra must not call external virtual bitmap methods");
            leftInput.clear(); rightInput.clear();
            escapedLeft.set(6); escapedRight.set(6);
            sameCapturedSelection(source, result, forward[operation], "operation" + operation);
            sameCapturedSelection(source, reversed, reverse[operation], "reverse" + operation);
            sameCapturedSelection(source, left, bits(0, 2), "left-preserved" + operation);
            sameCapturedSelection(source, right, bits(1, 2), "right-preserved" + operation);
        }

        BitSet outside = bits(0, 6); // physical owner has eight slots; logical window has four.
        LongBitmapFilterPlan valid = capture(source,
                new CloneSource("invalid-clone", bits(0), outside), "invalid-clone");
        sameCapturedSelection(source, valid, bits(0), "actual-bits-ignore-invalid-clone");
        outOfRange(source, new CloneSource("outside", outside, bits(0)), "outside-window");
        outOfRange(source, new CloneSource("boundary", bits(source.size()), bits(0)), "logical-upper-bound");
        LongIndexProjection empty = LongIndexProjection.snapshot(new long[0]);
        sameCapturedSelection(empty, capture(empty,
                new CloneSource("empty", bits(), bits(0)), "empty"), bits(), "empty-snapshot");
        outOfRange(empty, new CloneSource("nonempty", bits(0), bits()), "empty-domain-bound");

        BitSet normal = bits(0, 2);
        LongBitmapFilterPlan captured = LongBitmapFilterPlan.fromBits(source, normal);
        normal.clear();
        sameCapturedSelection(source, captured, bits(0, 2), "plain-source-snapshot");
        LongBitmapFilterPlan recaptured = LongBitmapFilterPlan.fromBits(source, captured.bitsCopy());
        sameCapturedSelection(source, recaptured, bits(0, 2), "plain-recapture");
    }

    private static void identityAndNativeBoundary() throws ReflectiveOperationException {
        LongIndexProjection source = domain();
        LongBitmapFilterPlan all = LongBitmapFilterPlan.all(source);
        LongIndexProjection projection = all.projection();
        for (String name : List.of("values", "indices")) {
            Field field = LongIndexProjection.class.getDeclaredField(name);
            field.setAccessible(true);
            check(field.get(source) == field.get(projection), "all-selected immutable " + name + " sharing");
        }
        check(all.projection() == all.projection(IndexMaskCompactor.Backend.JAVA), "Java cache identity");
        check(LongBitmapFilterPlan.none(source).projection().isEmpty(), "empty selection");
        try {
            all.and(LongBitmapFilterPlan.all(domain()));
            throw new AssertionError("different domain");
        } catch (IllegalArgumentException expected) {
            check(true, "strict source identity");
        }
        if (IndexMaskCompactor.nativeAvailable()) {
            check(Arrays.equals(projection.physicalIndices(),
                    all.projection(IndexMaskCompactor.Backend.NATIVE_REQUIRED).physicalIndices()),
                    "required native parity");
        } else {
            try {
                all.projection(IndexMaskCompactor.Backend.NATIVE_REQUIRED);
                throw new AssertionError("required native must not use Java cache");
            } catch (UnsatisfiedLinkError expected) {
                check(true, "required native refusal");
            }
        }
        int[] calls = {0};
        LongPredicate predicate = value -> { calls[0]++; return value >= 0; };
        LongBitmapFilterPlan prepared = LongBitmapFilterPlan.where(source, predicate);
        check(calls[0] == source.size(), "one preparation per occurrence");
        prepared.projection(); prepared.sortedAscending(); prepared.sortedDescending();
        check(calls[0] == source.size(), "no predicate replay during reuse");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 0) throw new IllegalArgumentException("no arguments");
        checks = 0;
        TAPE.setLength(0);
        randomized();
        hostileOrigins();
        identityAndNativeBoundary();
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(TAPE.toString().getBytes(StandardCharsets.UTF_8)));
        System.out.println("M3_BITMAP_ORDINAL_SELECTION_PASS checks=" + checks + " seed=" + SEED
                + " opaqueTranscript=" + digest + " native=" + IndexMaskCompactor.nativeAvailable());
    }
}

// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.arrays;

import java.util.Random;

/** Differential oracle for the primitive addressed-bit router. */
final class AddressedBitsSelfTest {
    private static long checks;

    private AddressedBitsSelfTest() {
    }

    public static void main(String[] args) {
        randomizedPrograms();
        identityAndConstants();
        invalidProgramsRefuse();
        System.out.println("M3_ADDRESSED_BITS_PASS checks=" + checks);
    }

    private static void randomizedPrograms() {
        Random random = new Random(0x4144445245535345L);
        for (AddressedBits.Kind kind : AddressedBits.Kind.values()) {
            for (int trial = 0; trial < 100; trial++) {
                AddressedBits.Program program = AddressedBits.Program.EMPTY;
                for (int operation = 0; operation < 24; operation++) {
                    int code = 1 + random.nextInt(9);
                    program = program.append(code, operand(random, kind, code));
                }
                AddressedBits compiled = AddressedBits.compile(kind, program);
                for (int sample = 0; sample < 256; sample++) {
                    long input = kind == AddressedBits.Kind.BYTE
                            ? (byte) sample : kind.narrow(random.nextLong());
                    equal(oracle(kind, program, input), compiled.apply(kind, input),
                            "random " + kind + " trial=" + trial + " sample=" + sample);
                }
                for (long input : new long[] {
                        0L, -1L, Long.MIN_VALUE, Long.MAX_VALUE,
                        0x5555555555555555L, 0xaaaaaaaaaaaaaaaaL}) {
                    long value = kind.narrow(input);
                    equal(oracle(kind, program, value), compiled.apply(kind, value),
                            "boundary " + kind + " trial=" + trial);
                }
            }
        }
    }

    private static long operand(Random random, AddressedBits.Kind kind, int code) {
        int width = kind.width();
        return switch (code) {
            case AddressedBits.AND, AddressedBits.OR, AddressedBits.XOR -> random.nextLong();
            case AddressedBits.SHL, AddressedBits.SHR, AddressedBits.USHR -> random.nextInt();
            case AddressedBits.BSWAP -> 0L;
            case AddressedBits.EXTRACT -> {
                int count = random.nextInt(width + 1);
                int source = random.nextInt(width - count + 1);
                yield ((long) source << 32) | (count & 0xffff_ffffL);
            }
            case AddressedBits.DEPOSIT -> {
                int count = random.nextInt(width + 1);
                int source = random.nextInt(width - count + 1);
                int destination = random.nextInt(width - count + 1);
                yield ((long) source << 32) | ((long) count << 16) | destination;
            }
            default -> throw new AssertionError(code);
        };
    }

    private static long oracle(
            AddressedBits.Kind kind, AddressedBits.Program program, long input) {
        long value = input;
        for (int i = 0; i < program.size(); i++) {
            value = transform(kind, value, program.operationAt(i), program.operandAt(i));
        }
        return value;
    }

    private static long transform(
            AddressedBits.Kind kind, long value, int operation, long operand) {
        int width = kind.width();
        long wordMask = width == Long.SIZE ? -1L : (1L << width) - 1L;
        long unsigned = value & wordMask;
        if (operation == AddressedBits.BSWAP) {
            return switch (kind) {
                case BYTE -> value;
                case CHAR -> Character.reverseBytes((char) value);
                case SHORT -> Short.reverseBytes((short) value);
                case INT -> Integer.reverseBytes((int) value);
                case LONG -> Long.reverseBytes(value);
            };
        }
        if (operation == AddressedBits.EXTRACT) {
            int source = (int) (operand >>> 32);
            int count = (int) operand;
            long mask = count == Long.SIZE ? -1L
                    : count == 0 ? 0L : (1L << count) - 1L;
            return kind.narrow((unsigned >>> source) & mask);
        }
        if (operation == AddressedBits.DEPOSIT) {
            int source = (int) (operand >>> 32);
            int count = (int) ((operand >>> 16) & 0xffffL);
            int destination = (int) (operand & 0xffffL);
            long mask = count == Long.SIZE ? -1L
                    : count == 0 ? 0L : (1L << count) - 1L;
            return kind.narrow(((unsigned >>> source) & mask) << destination);
        }

        long result;
        if (kind == AddressedBits.Kind.LONG) {
            result = switch (operation) {
                case AddressedBits.AND -> value & operand;
                case AddressedBits.OR -> value | operand;
                case AddressedBits.XOR -> value ^ operand;
                case AddressedBits.SHL -> value << (int) operand;
                case AddressedBits.SHR -> value >> (int) operand;
                case AddressedBits.USHR -> value >>> (int) operand;
                default -> throw new AssertionError(operation);
            };
        } else {
            int promotedValue = (int) value;
            int promotedOperand = (int) operand;
            result = switch (operation) {
                case AddressedBits.AND -> promotedValue & promotedOperand;
                case AddressedBits.OR -> promotedValue | promotedOperand;
                case AddressedBits.XOR -> promotedValue ^ promotedOperand;
                case AddressedBits.SHL -> promotedValue << promotedOperand;
                case AddressedBits.SHR -> promotedValue >> promotedOperand;
                case AddressedBits.USHR -> promotedValue >>> promotedOperand;
                default -> throw new AssertionError(operation);
            };
        }
        return kind.narrow(result);
    }

    private static void identityAndConstants() {
        for (AddressedBits.Kind kind : AddressedBits.Kind.values()) {
            AddressedBits identity = AddressedBits.compile(kind, AddressedBits.Program.EMPTY);
            check(identity.identity, "empty program must be identity");
            check(!identity.constant, "identity is not a constant");
            equal(kind.narrow(-1L), identity.apply(kind, kind.narrow(-1L)), "identity value");

            AddressedBits zero = AddressedBits.compile(kind,
                    AddressedBits.Program.EMPTY.append(AddressedBits.AND, 0L));
            check(zero.constant, "AND zero must be constant");
            equal(0L, zero.apply(kind, kind.narrow(-1L)), "constant zero");

            AddressedBits ones = AddressedBits.compile(kind,
                    AddressedBits.Program.EMPTY.append(AddressedBits.OR, -1L));
            check(ones.constant, "OR all ones must be constant");
            equal(kind.narrow(-1L), ones.apply(kind, 0L), "constant ones");

            AddressedBits.Program byteSwap = AddressedBits.Program.EMPTY
                    .append(AddressedBits.BSWAP, 0L)
                    .append(AddressedBits.BSWAP, 0L);
            check(AddressedBits.compile(kind, byteSwap).identity,
                    "two byte swaps cancel");
        }
    }

    private static void invalidProgramsRefuse() {
        for (AddressedBits.Kind kind : AddressedBits.Kind.values()) {
            int width = kind.width();
            AddressedBits.Program invalidExtract = AddressedBits.Program.EMPTY.append(
                    AddressedBits.EXTRACT, ((long) width << 32) | 1L);
            expect(IllegalArgumentException.class,
                    () -> AddressedBits.compile(kind, invalidExtract));

            AddressedBits.Program invalidDeposit = AddressedBits.Program.EMPTY.append(
                    AddressedBits.DEPOSIT, ((long) 0 << 32) | ((long) 1 << 16) | width);
            expect(IllegalArgumentException.class,
                    () -> AddressedBits.compile(kind, invalidDeposit));
        }
        AddressedBits.Program tooLong = AddressedBits.Program.EMPTY;
        for (int i = 0; i < AddressedBits.MAX_OPERATIONS; i++) {
            tooLong = tooLong.append(AddressedBits.SHL + (i % 3), i + 1L);
        }
        AddressedBits.Program finalProgram = tooLong;
        expect(IllegalArgumentException.class,
                () -> finalProgram.append(AddressedBits.BSWAP, 0L));
        expect(IllegalArgumentException.class,
                () -> AddressedBits.Program.EMPTY.append(100, 0L));
    }

    private static void equal(long expected, long actual, String message) {
        checks++;
        if (expected != actual) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void expect(Class<? extends Throwable> type, Runnable action) {
        checks++;
        try {
            action.run();
        } catch (Throwable failure) {
            if (type.isInstance(failure)) {
                return;
            }
            throw new AssertionError("wrong refusal: " + failure, failure);
        }
        throw new AssertionError("expected " + type.getName());
    }
}

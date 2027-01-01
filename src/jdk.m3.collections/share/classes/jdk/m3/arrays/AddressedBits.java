// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.arrays;

import java.util.Arrays;
import java.util.Objects;

/**
 * Compiles a bounded unary bit program into exact input-bit routes.
 *
 * <p>The route descriptor stores only primitive parallel lanes. Compilation is cold; applying a
 * compiled descriptor reads the input value once per route and does not allocate.
 *
 * <p>Algorithm lineage: Synexia {@code MIndexAddressedBits}, Apache-2.0,
 * blob {@code 2694b63a9299f5e04d503798d52523340e5c3e99} at
 * {@code hsoliwal/com.synexia} commit
 * {@code 11c94feb18155a53cc213708c353791132edc4a7}; canonical packet
 * {@code synexia-indexstring/recipes/addressed-bit-routing-v4-20261003}.
 */
final class AddressedBits {
    static final int AND = 1;
    static final int OR = 2;
    static final int XOR = 3;
    static final int SHL = 4;
    static final int SHR = 5;
    static final int USHR = 6;
    static final int BSWAP = 7;
    static final int EXTRACT = 8;
    static final int DEPOSIT = 9;
    static final int MAX_OPERATIONS = 64;

    enum Kind {
        BYTE(1), CHAR(2), SHORT(2), INT(4), LONG(8);

        private final int bytes;

        Kind(int bytes) {
            this.bytes = bytes;
        }

        int bytes() {
            return bytes;
        }

        int width() {
            return bytes * Byte.SIZE;
        }

        int promotedWidth() {
            return this == LONG ? Long.SIZE : Integer.SIZE;
        }

        long narrow(long value) {
            return switch (this) {
                case BYTE -> (byte) value;
                case CHAR -> (char) value;
                case SHORT -> (short) value;
                case INT -> (int) value;
                case LONG -> value;
            };
        }
    }

    /** Immutable, bounded sequence of primitive operations; never stores input values. */
    static final class Program {
        static final Program EMPTY = new Program(new int[0], new long[0]);

        private final int[] operations;
        private final long[] operands;

        private Program(int[] operations, long[] operands) {
            this.operations = operations;
            this.operands = operands;
        }

        Program append(int operation, long operand) {
            if (operation < AND || operation > DEPOSIT) {
                throw new IllegalArgumentException("unsupported bit operation");
            }
            int length = operations.length;
            if (length > 0 && operation <= XOR
                    && operations[length - 1] == operation) {
                long[] updated = operands.clone();
                updated[length - 1] = switch (operation) {
                    case AND -> updated[length - 1] & operand;
                    case OR -> updated[length - 1] | operand;
                    case XOR -> updated[length - 1] ^ operand;
                    default -> throw new AssertionError(operation);
                };
                return new Program(operations, updated);
            }
            if (operation == BSWAP && length > 0
                    && operations[length - 1] == BSWAP) {
                return new Program(Arrays.copyOf(operations, length - 1),
                        Arrays.copyOf(operands, length - 1));
            }
            if (length == MAX_OPERATIONS) {
                throw new IllegalArgumentException("transform budget exceeded");
            }
            int[] nextOperations = Arrays.copyOf(operations, length + 1);
            long[] nextOperands = Arrays.copyOf(operands, length + 1);
            nextOperations[length] = operation;
            nextOperands[length] = operand;
            return new Program(nextOperations, nextOperands);
        }

        int size() {
            return operations.length;
        }

        int operationAt(int index) {
            return operations[index];
        }

        long operandAt(int index) {
            return operands[index];
        }
    }

    /** Route mode: shift an input word, or broadcast one input bit over a mask. */
    private static final int SHIFT_ROUTE = 0;
    private static final int BIT_BROADCAST_ROUTE = 1;

    final int[] modes;
    final int[] shifts;
    final long[] masks;
    final long xor;
    final boolean identity;
    final boolean constant;

    private AddressedBits(
            int[] modes,
            int[] shifts,
            long[] masks,
            long xor,
            boolean identity,
            boolean constant) {
        this.modes = modes;
        this.shifts = shifts;
        this.masks = masks;
        this.xor = xor;
        this.identity = identity;
        this.constant = constant;
    }

    long apply(Kind kind, long value) {
        Objects.requireNonNull(kind, "kind");
        if (identity) {
            return value;
        }
        long output = xor;
        for (int i = 0; i < modes.length; i++) {
            long moved = modes[i] == BIT_BROADCAST_ROUTE
                    ? -((value >>> shifts[i]) & 1L)
                    : shifts[i] >= 0 ? value << shifts[i] : value >>> -shifts[i];
            output ^= moved & masks[i];
        }
        return kind.narrow(output);
    }

    static AddressedBits compile(Kind kind, Program program) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(program, "program");
        int width = kind.width();
        int promoted = kind.promotedWidth();

        // -1 represents constant zero, -2 constant one, and bit+64 a complemented input bit.
        int[] bits = new int[Long.SIZE];
        int[] scratch = new int[Long.SIZE];
        Arrays.fill(bits, -1);
        for (int bit = 0; bit < width; bit++) {
            bits[bit] = bit;
        }

        for (int operationIndex = 0; operationIndex < program.size(); operationIndex++) {
            int operation = program.operationAt(operationIndex);
            long operand = program.operandAt(operationIndex);
            validateOperand(kind, operation, operand);

            int extension = kind == Kind.CHAR ? -1 : bits[width - 1];
            for (int bit = width; bit < promoted; bit++) {
                bits[bit] = extension;
            }
            int distance = (int) operand & (promoted - 1);
            for (int bit = 0; bit < width; bit++) {
                int token = bits[bit];
                boolean set = ((operand >>> bit) & 1L) != 0;
                scratch[bit] = switch (operation) {
                    case AND -> set ? token : -1;
                    case OR -> set ? -2 : token;
                    case XOR -> !set ? token
                            : token == -1 ? -2 : token == -2 ? -1 : token ^ 64;
                    case SHL -> bit >= distance ? bits[bit - distance] : -1;
                    case SHR -> bit + distance < promoted
                            ? bits[bit + distance] : bits[promoted - 1];
                    case USHR -> bit + distance < promoted ? bits[bit + distance] : -1;
                    case BSWAP -> {
                        int source = (width - Byte.SIZE - (bit & ~7)) + (bit & 7);
                        yield bits[source];
                    }
                    case EXTRACT -> {
                        int source = (int) (operand >>> 32);
                        int count = (int) operand;
                        yield bit < count ? bits[source + bit] : -1;
                    }
                    case DEPOSIT -> {
                        int source = (int) (operand >>> 32);
                        int count = (int) ((operand >>> 16) & 0xffffL);
                        int destination = (int) (operand & 0xffffL);
                        yield bit >= destination && bit < destination + count
                                ? bits[source + bit - destination] : -1;
                    }
                    default -> throw new IllegalArgumentException("unsupported bit operation");
                };
            }
            int[] swap = bits;
            bits = scratch;
            scratch = swap;
        }

        boolean isIdentity = true;
        long xor = 0;
        for (int bit = 0; bit < width; bit++) {
            isIdentity &= bits[bit] == bit;
            if (bits[bit] == -2 || bits[bit] >= Long.SIZE) {
                xor |= 1L << bit;
            }
            if (bits[bit] >= 0) {
                bits[bit] &= Long.SIZE - 1;
            }
        }
        if (isIdentity) {
            return new AddressedBits(new int[0], new int[0], new long[0], 0, true, false);
        }

        // At most one route is emitted per output bit. Fixed-size primitive scratch lanes avoid
        // boxing and are compacted once after the bit mapping has been fully derived.
        int[] routeModes = new int[width];
        int[] routeShifts = new int[width];
        long[] routeMasks = new long[width];
        int routeCount = 0;
        while (true) {
            int[] deltas = new int[127];
            int[] origins = new int[Long.SIZE];
            int best = 0;
            int mode = SHIFT_ROUTE;
            int shift = 0;
            for (int bit = 0; bit < width; bit++) {
                if (bits[bit] >= 0) {
                    int delta = bit - bits[bit];
                    deltas[delta + 63]++;
                    origins[bits[bit]]++;
                }
            }
            for (int i = 0; i < deltas.length; i++) {
                if (deltas[i] > best) {
                    best = deltas[i];
                    shift = i - 63;
                }
            }
            for (int i = 0; i < origins.length; i++) {
                if (origins[i] > best) {
                    best = origins[i];
                    mode = BIT_BROADCAST_ROUTE;
                    shift = i;
                }
            }
            if (best == 0) {
                break;
            }

            long mask = 0;
            for (int bit = 0; bit < width; bit++) {
                if (bits[bit] >= 0
                        && (mode == SHIFT_ROUTE
                                ? bit - bits[bit] == shift : bits[bit] == shift)) {
                    mask |= 1L << bit;
                    bits[bit] = -1;
                }
            }
            routeModes[routeCount] = mode;
            routeShifts[routeCount] = shift;
            routeMasks[routeCount] = mask;
            routeCount++;
        }

        return new AddressedBits(
                Arrays.copyOf(routeModes, routeCount),
                Arrays.copyOf(routeShifts, routeCount),
                Arrays.copyOf(routeMasks, routeCount),
                xor,
                false,
                routeCount == 0);
    }

    private static void validateOperand(Kind kind, int operation, long operand) {
        int width = kind.width();
        if (operation == EXTRACT) {
            int source = (int) (operand >>> 32);
            int count = (int) operand;
            checkRange(width, source, count, "extract");
        } else if (operation == DEPOSIT) {
            int source = (int) (operand >>> 32);
            int count = (int) ((operand >>> 16) & 0xffffL);
            int destination = (int) (operand & 0xffffL);
            checkRange(width, source, count, "deposit source");
            checkRange(width, destination, count, "deposit destination");
        }
    }

    private static void checkRange(int width, int start, int count, String operation) {
        if (start < 0 || count < 0 || start > width || count > width - start) {
            throw new IllegalArgumentException(operation + " bit range outside element");
        }
    }
}

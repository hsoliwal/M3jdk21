/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary M3Automaton.copy refuses lanes whose combined length has no int value with
 *          ArithmeticException before it changes anything, instead of writing wrapped offsets,
 *          states and accept bits and then failing
 * @modules java.base/jdk.internal.mindex:+open
 * @run main/othervm -Xmx256m AutomatonCopyOverflowTest
 */

import java.lang.reflect.Field;
import jdk.internal.mindex.M3Automaton;

/**
 * Lanes of 2^31 ints need 8 GiB, so the lane ends of the copied automaton are set by reflection
 * on a small one; its arrays stay short.
 */
public final class AutomatonCopyOverflowTest {
    private static int checks;
    private static int failed;

    private AutomatonCopyOverflowTest() { }

    public static void main(String[] args) throws Exception {
        refused("nextTransition", Integer.MAX_VALUE - 1);
        refused("nextState", Integer.MAX_VALUE - 1);

        // A copy whose lanes fit renumbers the other automaton as before
        M3Automaton target = automaton('a');
        target.copy(automaton('b'));
        check(target.getNumStates() == 4 && target.getNumTransitions() == 2
                && target.step(0, 'a') == 1 && target.step(2, 'b') == 3 && target.isAccept(3)
                && !target.isAccept(2), "copy of two states and one transition");

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("AutomatonCopyOverflowTest PASS checks=" + checks);
    }

    /** Two states, one transition from 0 to 1 on {@code label}, 1 accepts. */
    private static M3Automaton automaton(char label) {
        M3Automaton automaton = new M3Automaton();
        int start = automaton.createState();
        int end = automaton.createState();
        automaton.addTransition(start, end, label);
        automaton.setAccept(end, true);
        automaton.finishState();
        return automaton;
    }

    private static void refused(String lane, int end) throws Exception {
        String what = "copy of an automaton whose " + lane + " is " + end;
        M3Automaton target = automaton('a');
        M3Automaton other = automaton('b');
        Field field = M3Automaton.class.getDeclaredField(lane);
        field.setAccessible(true);
        field.setInt(other, end);
        try {
            target.copy(other);
            check(false, what + ": copied, " + target.getNumStates() + " states");
        } catch (ArithmeticException expected) {
            check(target.getNumStates() == 2 && target.getNumTransitions() == 1
                    && !target.isAccept(3) && target.step(0, 'a') == 1,
                    what + ": refused, " + target.getNumStates() + " states, accept(3) "
                    + target.isAccept(3));
        } catch (RuntimeException wrong) {
            check(false, what + ": expected ArithmeticException, got " + wrong + "; now "
                    + target.getNumStates() + " states, accept(3) " + target.isAccept(3));
        }
    }

    private static void check(boolean result, String what) {
        checks++;
        if (!result) {
            failed++;
            System.out.println("failed: " + what);
        } else {
            System.out.println("ok: " + what);
        }
    }
}

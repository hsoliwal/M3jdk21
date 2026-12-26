// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary CharSequenceCursor validates the cut positions it keeps
 * @modules jdk.jdi java.base/jdk.m3.regexcursor
 * @run build TestScaffold VMConnection TargetListener TargetAdapter
 * @run driver CursorCutSnapshotTest --add-exports=java.base/jdk.m3.regexcursor=ALL-UNNAMED
 */

import com.sun.jdi.ArrayReference;
import com.sun.jdi.ThreadReference;
import jdk.m3.regexcursor.CharSequenceCursor;

public class CursorCutSnapshotTest extends TestScaffold {
    public static void main(String[] args) throws Exception {
        new CursorCutSnapshotTest(args).startTests();
    }

    private CursorCutSnapshotTest(String[] args) {
        super(args);
    }

    @Override
    protected void runTests() throws Exception {
        startToMain(Target.class.getName());
        changeCutAfterCopy(1);
        changeCutAfterCopy(4);
        resumeToVMDisconnect();
    }

    // Stop between the copy and validation, without depending on line numbers or timing.
    private void changeCutAfterCopy(int replacement) throws Exception {
        var entry = resumeTo("jdk.m3.regexcursor.CharSequenceCursor", "chunked",
                "(Ljava/lang/CharSequence;[I)Ljdk/m3/regexcursor/CharSequenceCursor;");
        ThreadReference thread = entry.thread();
        var cuts = (ArrayReference) thread.frame(0).getArgumentValues().get(1);
        var copy = findMethod(findReferenceType("java.util.Arrays"), "copyOf", "([II)[I");
        var breakpoint = eventRequestManager().createBreakpointRequest(copy.location());
        breakpoint.addThreadFilter(thread);
        breakpoint.addCountFilter(1);
        breakpoint.enable();
        waitForRequestedEvent(breakpoint);
        if (!stepOut(thread).location().method().equals(entry.location().method())) {
            throw new AssertionError("Expected to return to chunked");
        }
        cuts.setValue(0, vm().mirrorOf(replacement));
    }

    public static class Target {
        public static void main(String[] args) {
            int[] cuts = {4};
            try {
                CharSequenceCursor.chunked("abc", cuts);
                throw new AssertionError("Accepted the out-of-range copy");
            } catch (IllegalArgumentException expected) {
                if (cuts[0] != 1) throw new AssertionError("Caller cut was not changed");
            }

            var cursor = CharSequenceCursor.chunked("abc", cuts);
            if (cuts[0] != 4 || cursor.chunkLength() != 1 || !cursor.advance()
                    || cursor.offset() != 1 || cursor.chunkLength() != 2 || cursor.advance()) {
                throw new AssertionError("Lost the valid copy");
            }
        }
    }
}

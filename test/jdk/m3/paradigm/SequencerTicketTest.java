/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Only the ticket that is being served can leave a sequencer; another one does not open it
 *          for two threads, nor skip the ticket of a waiting thread
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main SequencerTicketTest
 */

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import jdk.internal.m3.paradigm.context.AbstractSequencer;

public class SequencerTicketTest {
    public static void main(String[] args) throws Exception {
        AbstractSequencer sequencer = new AbstractSequencer() { };
        long ticket = sequencer.enter();
        refused(sequencer, ticket + 1);
        sequencer.exit(ticket);
        refused(sequencer, ticket);
        refused(sequencer, ticket + 1);
        if (sequencer.currentServing() != 1) throw new AssertionError(sequencer);

        // The next ticket is served, and the one after it.
        for (int turn = 0; turn < 2; turn++) {
            CompletableFuture.supplyAsync(sequencer::enter, Thread::startVirtualThread)
                    .thenAccept(sequencer::exit).get(60, TimeUnit.SECONDS);
        }
        if (sequencer.currentServing() != 3 || sequencer.nextTicket() != 3) {
            throw new AssertionError(sequencer);
        }
    }

    private static void refused(AbstractSequencer sequencer, long ticket) {
        long served = sequencer.currentServing();
        try {
            sequencer.exit(ticket);
        } catch (IllegalMonitorStateException expected) {
            if (sequencer.currentServing() == served) return;
        }
        throw new AssertionError("ticket " + ticket + " left " + sequencer);
    }
}

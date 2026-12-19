/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Closing one observer handle twice leaves the other registrations of that observer
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.contract
 * @run main ObserverHandleTest
 */

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import jdk.internal.m3.paradigm.contract.GoFPatterns;

public class ObserverHandleTest {
    public static void main(String[] args) throws Exception {
        GoFPatterns.Subject<String> subject = new GoFPatterns.Subject<>();
        List<String> seen = new ArrayList<>();
        Consumer<String> observer = seen::add;
        AutoCloseable first = subject.subscribe(observer);
        AutoCloseable second = subject.subscribe(observer);
        first.close();
        first.close();
        subject.publish("one");
        if (!seen.equals(List.of("one")) || subject.observerCount() != 1) {
            throw new AssertionError(seen + ", " + subject.observerCount() + " observers");
        }
        second.close();
        subject.publish("two");
        if (seen.size() != 1) throw new AssertionError(seen);
    }
}

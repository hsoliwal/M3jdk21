/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The logging helpers log the values and the exception they are given and never throw
 *          themselves; an interface without a package gets a usable implementation name
 * @modules java.logging
 *          jdk.m3.collections/jdk.internal.m3.collections
 *          jdk.m3.paradigm/jdk.internal.m3.paradigm.annotation
 * @run main/othervm LoggingAndNamesTest
 */

import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import jdk.internal.m3.collections.PlaceholderLogger;
import jdk.internal.m3.paradigm.annotation.LoggingUtils;
import jdk.internal.m3.paradigm.annotation.StringUtils;

public class LoggingAndNamesTest {
    private static final List<String> LINES = new ArrayList<>();

    private static final class Recorder implements System.Logger {
        @Override
        public String getName() {
            return "recorder";
        }

        @Override
        public boolean isLoggable(Level level) {
            return true;
        }

        @Override
        public void log(Level level, ResourceBundle bundle, String text, Throwable thrown) {
            LINES.add(level + " " + text + " " + thrown);
        }

        @Override
        public void log(Level level, ResourceBundle bundle, String format, Object... params) {
            LINES.add(level + " " + format);
        }
    }

    public static void main(String[] args) {
        Recorder recorder = new Recorder();
        PlaceholderLogger logger = () -> recorder;
        LoggingUtils.logStart(logger, "Processing 50%", "spec", "S1");
        expect("INFO Processing 50%: spec = S1");
        LoggingUtils.logInfo(logger, "{} of {}", 1, 2);
        expect("INFO 1 of 2");
        LoggingUtils.logError(logger, "it broke", new IllegalStateException("why"));
        expect("ERROR it broke java.lang.IllegalStateException: why");

        // An object without these methods falls back to the logger of the helper class.
        Logger root = Logger.getLogger("");
        for (Handler handler : root.getHandlers()) root.removeHandler(handler);
        root.addHandler(new Handler() {
            @Override
            public void publish(LogRecord log) {
                LINES.add(log.getMessage());
            }

            @Override
            public void flush() { }

            @Override
            public void close() { }
        });
        LoggingUtils.logStart("no logger", "Processing 50% done", "spec", "S1");
        expect("[INFO] Processing 50% done: spec = S1");
        LoggingUtils.logInfo("no logger", "{} of {}", 1, 2);
        expect("[INFO] 1 of 2");
        LoggingUtils.logError("no logger", "it broke", new IllegalStateException("why"));
        expect("[ERROR] it broke");

        equal("com.example.impl.UserServiceImpl",
                StringUtils.computeImplName("com.example.IUserService"));
        equal("impl.UserServiceImpl", StringUtils.computeImplName("IUserService"));
    }

    private static void expect(String line) {
        equal(List.of(line).toString(), LINES.toString());
        LINES.clear();
    }

    private static void equal(String wanted, String got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}

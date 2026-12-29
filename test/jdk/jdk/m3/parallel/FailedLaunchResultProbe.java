/* SPDX-License-Identifier: Apache-2.0 */
/*
 * @test
 * @summary A failed execution attempt invalidates the previous result
 * @modules m3.parallel/jdk.m3.parallel m3.parallel/jdk.m3.parallel.spi
 * @run main/othervm FailedLaunchResultProbe
 */
import java.util.Set;
import jdk.m3.parallel.Backend;
import jdk.m3.parallel.Grid1D;
import jdk.m3.parallel.IntBuffer;
import jdk.m3.parallel.KernelId;
import jdk.m3.parallel.Plan;
import jdk.m3.parallel.Result;
import jdk.m3.parallel.Transfer;
import jdk.m3.parallel.spi.BackendProvider;
import jdk.m3.parallel.spi.DeviceProgram;
import jdk.m3.parallel.spi.Probe;

/** Fault injection through the real public backend SPI, not a hardware test. */
public final class FailedLaunchResultProbe {
    private static final KernelId KERNEL = KernelId.of("test.failure.v1");
    private static final RuntimeException FAILURE = new IllegalStateException("injected failure");
    private static final Error FATAL = new AssertionError("injected error");

    private static final class Program implements DeviceProgram {
        final int[] resident = new int[2];
        boolean failUpload;
        boolean failLaunch;
        boolean failWithError;
        int closes;
        int calls;

        public void upload(int slot, IntBuffer host) {
            calls++;
            resident[slot] = host.get(0);
            if (failUpload) fail();
        }

        public void download(int slot, IntBuffer host) {
            calls++;
            host.set(0, resident[slot]);
        }

        public void launch() {
            calls++;
            resident[1] = resident[0] + 1;
            if (failLaunch) fail();
        }

        private void fail() {
            if (failWithError) throw FATAL;
            throw FAILURE;
        }

        public void close() {
            closes++;
        }
    }

    private record Provider(Program program) implements BackendProvider {
        public String id() { return "fault-injection"; }
        public Set<Backend.Capability> capabilities() { return Set.of(Backend.Capability.CPU); }
        public int score() { return 1; }
        public Probe probe() { return Probe.ready(); }
        public boolean supports(KernelId kernel) { return KERNEL.equals(kernel); }
        public DeviceProgram prepare(KernelId kernel, Grid1D grid, int[] lengths) {
            return program;
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static boolean rejected(Runnable action) {
        try {
            action.run();
            return false;
        } catch (IllegalStateException expected) {
            return true;
        }
    }

    private static int probe(boolean uploadFailure, boolean fatal) {
        Program program = new Program();
        IntBuffer input = IntBuffer.of(10);
        IntBuffer output = IntBuffer.of(-1);
        int failures = 0;
        try (Plan plan = Plan.builder(Backend.fromProvider(new Provider(program)))
                .kernel(KERNEL).grid(Grid1D.of(1, 1))
                .bind(input, Transfer.EACH_LAUNCH).bind(output, Transfer.ON_DEMAND).build()) {
            Result previous = plan.execute();
            previous.download(output);
            check(output.get(0) == 11, "initial execution");
            input.set(0, 99);
            program.failUpload = uploadFailure;
            program.failLaunch = !uploadFailure;
            program.failWithError = fatal;
            try {
                plan.execute();
                throw new AssertionError("failure not propagated");
            } catch (RuntimeException | Error observed) {
                check(observed == (fatal ? FATAL : FAILURE), "exception identity");
            }
            check(plan.session().launches() == 1, "only completed launches count");
            check(plan.isOpen(), "failure does not change plan ownership");
            program.failUpload = program.failLaunch = false;
            int callsBefore = program.calls;
            IntBuffer target = uploadFailure ? input : output;
            target.set(0, -777);
            boolean downloadRejected = rejected(() -> previous.download(target));
            int observed = target.get(0);
            boolean uploadRejected = rejected(() -> previous.upload(target));
            int calls = program.calls - callsBefore;
            if (!downloadRejected || !uploadRejected || calls != 0 || observed != -777) {
                failures++;
            }
            System.out.printf("%s/%s: downloadRejected=%s uploadRejected=%s host=%d calls=%d%n",
                    uploadFailure ? "UPLOAD" : "LAUNCH", fatal ? "ERROR" : "EXCEPTION",
                    downloadRejected, uploadRejected, observed, calls);
            input.set(0, 20);
            Result next = plan.execute();
            check(next.launch() == 2, "retry retains completed-launch numbering");
            next.download(output);
            check(output.get(0) == 21, "retry output");
            check(rejected(() -> previous.download(output)), "older result superseded");
        }
        check(program.closes == 1, "close once");
        return failures;
    }

    public static void main(String[] args) {
        int failures = probe(true, false) + probe(false, false)
                + probe(true, true) + probe(false, true);
        System.out.println("FAILED_LAUNCH_RESULT_PROBE failures=" + failures);
        if (failures != 0) throw new AssertionError("superseded result exposed changed state");
    }
}

/* SPDX-License-Identifier: Apache-2.0 */
/*
 * @test
 * @summary A nested completed launch must not survive a failed outer execution
 * @modules m3.parallel/jdk.m3.parallel m3.parallel/jdk.m3.parallel.spi
 * @run main/othervm ReentrantFailedAttemptRecoveryProbe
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

/** Independent recovery test; not the original Maven-emitted re-entry test. */
public final class ReentrantFailedAttemptRecoveryProbe {
    private static final KernelId KERNEL = KernelId.of("test.reentrant.recovery.v1");
    private static final RuntimeException EXCEPTION = new IllegalStateException("outer exception");
    private static final Error ERROR = new AssertionError("outer error");
    private static final class Program implements DeviceProgram {
        private final int[] resident = new int[2];
        Plan plan;
        Result nested;
        boolean nestedCall;
        boolean trigger;
        boolean uploadStage;
        boolean fatal;
        int transfers, closes;
        private void reenterAndFail() {
            if (!trigger || nestedCall) return;
            nestedCall = true;
            nested = plan.execute();
            nestedCall = false;
            resident[1] = 999;
            if (fatal) throw ERROR;
            throw EXCEPTION;
        }
        public void upload(int slot, IntBuffer host) {
            transfers++;
            resident[slot] = host.get(0);
            if (uploadStage) reenterAndFail();
        }
        public void launch() {
            resident[1] = resident[0] + 1;
            if (!uploadStage) reenterAndFail();
        }
        public void download(int slot, IntBuffer host) {
            transfers++;
            host.set(0, resident[slot]);
        }
        public void close() { closes++; }
    }
    private record Provider(Program program) implements BackendProvider {
        public String id() { return "reentrant-recovery"; }
        public Set<Backend.Capability> capabilities() { return Set.of(Backend.Capability.CPU); }
        public int score() { return 1; }
        public Probe probe() { return Probe.ready(); }
        public boolean supports(KernelId k) { return KERNEL.equals(k); }
        public DeviceProgram prepare(KernelId k, Grid1D grid, int[] lengths) { return program; }
    }
    private static void check(boolean c, String m) { if (!c) throw new AssertionError(m); }
    private static boolean rejected(Runnable f) {
        try { f.run(); return false; } catch (IllegalStateException expected) { return true; }
    }
    private static boolean exercise(boolean upload, boolean fatal) {
        Program p = new Program(); p.uploadStage = upload; p.fatal = fatal;
        IntBuffer in = IntBuffer.of(10), out = IntBuffer.of(-1);
        boolean good;
        try (Plan plan = Plan.builder(Backend.fromProvider(new Provider(p))).kernel(KERNEL)
                .grid(Grid1D.of(1, 1)).bind(in, Transfer.EACH_LAUNCH)
                .bind(out, Transfer.ON_DEMAND).build()) {
            p.plan = plan;
            Result first = plan.execute().download(out);
            check(first.launch() == 1 && out.get(0) == 11, "initial launch");
            p.trigger = true;
            in.set(0, 20);
            try { plan.execute(); throw new AssertionError("outer failure missing"); }
            catch (RuntimeException | Error e) {
                check(e == (fatal ? ERROR : EXCEPTION), "failure identity");
            }
            p.trigger = false;
            check(p.nested != null && p.nested.launch() == 2, "nested completed");
            check(plan.session().launches() == 2 && plan.isOpen(), "count and ownership");
            int before = p.transfers;
            out.set(0, -777);
            boolean download = rejected(() -> p.nested.download(out));
            int value = out.get(0);
            boolean uploadRefused = rejected(() -> p.nested.upload(out));
            int calls = p.transfers - before;
            good = download && uploadRefused && value == -777 && calls == 0;
            System.out.printf(
                    "%s/%s: nestedDownloadRefused=%s nestedUploadRefused=%s host=%d calls=%d%n",
                    upload ? "UPLOAD" : "LAUNCH", fatal ? "ERROR" : "EXCEPTION", download,
                    uploadRefused, value, calls);
            check(rejected(() -> first.download(out)), "earliest result superseded");
            in.set(0, 30);
            Result next = plan.execute().download(out);
            check(next.launch() == 3 && out.get(0) == 31, "retry");
            check(rejected(() -> p.nested.download(out)), "nested result superseded by retry");
        }
        check(p.closes == 1, "close once");
        return good;
    }
    public static void main(String[] args) {
        int failures = 0;
        for (boolean upload : new boolean[]{true, false}) {
            for (boolean fatal : new boolean[]{false, true}) {
                if (!exercise(upload, fatal)) failures++;
            }
        }
        System.out.println("REENTRANT_RECOVERY failures=" + failures);
        if (failures != 0) throw new AssertionError("nested result survived outer failure");
    }
}

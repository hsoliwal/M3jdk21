/*
 * @test
 * @summary M3WebPaint.add doubles the record lane with "ops.length * 2"; the record after 2^27
 *          (8 ints each = 2^30 ints) throws NegativeArraySizeException instead of growing.
 * @modules java.desktop/jdk.m3.swing.web.model
 * @run main/othervm -Djava.awt.headless=true -Xmx64g -XX:+UnlockExperimentalVMOptions -XX:+UseEpsilonGC M3WebPaintOpsGrowthOverflow
 */
/* SPDX-License-Identifier: Apache-2.0 */
import jdk.m3.swing.web.model.M3WebPaint;

public class M3WebPaintOpsGrowthOverflow {
    static final int N = (1 << 27) + 1;

    public static void main(String[] args) {
        M3WebPaint paint = new M3WebPaint();
        for (int i = 0; i < N; i++) paint.rect(i, 1, 2, 3, 0x123456); // site M3WebPaint.java:157
        check(paint.count() == N, "count " + paint.count());
        int last = N - 1;
        check(paint.get(last, M3WebPaint.F_OP) == M3WebPaint.RECT && paint.get(last, M3WebPaint.F_X) == last
                && paint.get(last, M3WebPaint.F_RGB) == 0x123456, "last record");
        check(paint.get(0, M3WebPaint.F_X) == 0 && paint.get(1 << 26, M3WebPaint.F_X) == 1 << 26, "early records");
        System.out.println("PASS M3WebPaint records=" + paint.count());
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}

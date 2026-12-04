// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

import java.util.Random;
import jdk.m3.viewport.M3ViewportSnapshot;

/** Pure pressure decision and cross-owner visible-row preservation proof. */
public final class OSOptionalWorkBudgetProof {
    private static long checks;
    private static long digest = 0x5f395a924e4739c9L;
    private static void yes(boolean test, String reason) {
        checks++;
        if (!test) throw new AssertionError("case="+checks+" "+reason);
    }
    private static void frame(long x) {
        digest = Long.rotateLeft(digest ^ x * 0x9e3779b97f4a7c15L, 9) * 0xc2b2ae3d27d4eb4fL;
    }
    private static OSMemoryPressure.Stall stall(double psi) {
        return new OSMemoryPressure.Stall(psi, psi / 2.0, psi / 4.0, 42L);
    }
    private static OSMemoryPressure.Snapshot sample(OSMemoryPressure.Scope scope,
            double some, double full, long used, long limit) {
        if (scope == OSMemoryPressure.Scope.UNAVAILABLE)
            return new OSMemoryPressure.Snapshot(scope,null,null,-1,-1);
        return new OSMemoryPressure.Snapshot(scope,stall(some),stall(full),used,limit);
    }
    private static void rejects(Runnable action) {
        try { action.run(); throw new AssertionError("invalid input accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    public static void main(String[] args) {
        var unknown=sample(OSMemoryPressure.Scope.UNAVAILABLE,0,0,-1,-1);
        var no=OSOptionalWorkBudget.plan(unknown,100,8,Long.MAX_VALUE);
        yes(!no.measured() && no.scope()==OSMemoryPressure.Scope.UNAVAILABLE,"unknown explicit");
        yes(no.availabilityRatio()==1.0 && no.extraRows()==100 && no.optionalWorkers()==8
                && no.optionalScratchBytes()==Long.MAX_VALUE,"unknown keeps capacity");
        yes(no.permitsNewOptionalWork(),"unknown policy does not pause");
        var normal=sample(OSMemoryPressure.Scope.CGROUP_V2,0,0,700,1000);
        var n=OSOptionalWorkBudget.plan(normal,100,8,10000);
        yes(n.measured() && n.availabilityRatio()==1.0,"soft boundaries retain requests");
        yes(n.extraRows()==100 && n.optionalWorkers()==8 && n.optionalScratchBytes()==10000,"normal unchanged");
        var pressure=sample(OSMemoryPressure.Scope.CGROUP_V2,20,0,500,1000);
        var paused=OSOptionalWorkBudget.plan(pressure,500,12,40960);
        yes(paused.measured() && paused.availabilityRatio()==0,"PSI hard stop");
        yes(paused.extraRows()==0 && paused.optionalWorkers()==0 && paused.optionalScratchBytes()==0
                && !paused.permitsNewOptionalWork(),"optional only pause");
        var cgroupHard=sample(OSMemoryPressure.Scope.CGROUP_V2,0,0,1000,1000);
        yes(OSOptionalWorkBudget.plan(cgroupHard,100,4,4096).availabilityRatio()==0,
                "cgroup hard stop");
        var host=sample(OSMemoryPressure.Scope.HOST,5,5,-1,-1);
        var hostPlan=OSOptionalWorkBudget.plan(host,120,8,1024);
        yes(hostPlan.scope()==OSMemoryPressure.Scope.HOST && hostPlan.measured(),"host scope retained");
        yes(hostPlan.extraRows()>0 && hostPlan.extraRows()<120,"host PSI influences optional rows");
        var over=sample(OSMemoryPressure.Scope.CGROUP_V2,0,0,4096,1000);
        yes(OSOptionalWorkBudget.plan(over,30,2,1000).availabilityRatio()==0,
                "over-limit not clamped to healthy");
        rejects(()->OSOptionalWorkBudget.plan(unknown,-1,0,0));
        rejects(()->OSOptionalWorkBudget.plan(unknown,0,-1,0));
        rejects(()->OSOptionalWorkBudget.plan(unknown,0,0,-1));
        rejects(()->new OSOptionalWorkBudget.Plan(OSMemoryPressure.Scope.UNAVAILABLE,true,1,0,0,0));
        rejects(()->new OSOptionalWorkBudget.Plan(OSMemoryPressure.Scope.HOST,true,Double.NaN,0,0,0));
        rejects(()->new OSOptionalWorkBudget.Plan(OSMemoryPressure.Scope.HOST,true,1.001,0,0,0));
        rejects(()->new OSOptionalWorkBudget.Plan(OSMemoryPressure.Scope.UNAVAILABLE,false,0,0,0,0));
        var zeros=OSOptionalWorkBudget.plan(normal,0,0,0);
        yes(zeros.extraRows()==0 && zeros.optionalWorkers()==0 && zeros.optionalScratchBytes()==0,"zero requests");
        Random random=new Random(20261202L);
        for(int i=0;i<100_000;i++) {
            var scope=i%19==0 ? OSMemoryPressure.Scope.UNAVAILABLE
                    : i%13==0 ? OSMemoryPressure.Scope.HOST : OSMemoryPressure.Scope.CGROUP_V2;
            double some=random.nextInt(10001)/100.0,full=random.nextInt(10001)/100.0;
            long limit=scope==OSMemoryPressure.Scope.CGROUP_V2 ? 1L+random.nextInt(20_000) : -1;
            long used=limit<0 ? -1 : random.nextInt(30000);
            var evidence=sample(scope,some,full,used,limit);
            int rows=random.nextInt(512),workers=random.nextInt(33);
            long bytes=i%7==0 ? Long.MAX_VALUE : random.nextInt(1_000_000_000);
            var decision=OSOptionalWorkBudget.plan(evidence,rows,workers,bytes);
            yes(decision.extraRows()>=0 && decision.extraRows()<=rows,"bounded rows");
            yes(decision.optionalWorkers()>=0 && decision.optionalWorkers()<=workers,"bounded workers");
            yes(decision.optionalScratchBytes()>=0 && decision.optionalScratchBytes()<=bytes,"bounded bytes");
            yes(decision.availabilityRatio()>=0 && decision.availabilityRatio()<=1,"bounded ratio");
            yes(decision.measured()==(scope!=OSMemoryPressure.Scope.UNAVAILABLE),"evidence flag");
            if(scope==OSMemoryPressure.Scope.UNAVAILABLE)yes(decision.availabilityRatio()==1,"no false pressure");
            frame(Double.doubleToRawLongBits(decision.availabilityRatio()));
            frame(decision.extraRows());frame(decision.optionalWorkers());frame(decision.optionalScratchBytes());
        }
        // End-to-end pure composition; pressure must never discard visible rows.
        var snap=new M3ViewportSnapshot(7,800,2,3,
                new long[]{100,101,102,103,104,105,106},
                new int[]{-50,-20,0,30,60,90,120},
                new int[]{30,30,30,30,30,30,30},
                new long[]{1,2,3,4,5,6,7});
        var compact=snap.compactOverscan(paused.extraRows());
        yes(compact.rowCount()==3 && compact.visibleCount()==3 && compact.visibleOffset()==0,
                "all overscan released");
        yes(compact.firstLogicalRow()==802 && compact.logicalId(0)==102 && compact.logicalId(2)==104,
                "visible keys and logical offset preserved");
        yes(compact.topPixel(0)==0 && compact.topPixel(2)==60 && compact.stateMask(2)==5,
                "absolute coordinates and flags preserved");
        yes(snap.rowCount()==7 && snap.logicalId(0)==100,"original snapshot unchanged");
        // Missing telemetry must not force a CPU/UI change.
        yes(snap.compactOverscan(OSOptionalWorkBudget.plan(unknown,4,0,0).extraRows())==snap,
                "unknown evidence returns same viewport owner");
        // Explicit live telemetry admission is permitted to report unavailable;
        // never infer healthy, failed, or non-Linux from a host-name string.
        var live=OSOptionalWorkBudget.sample(12,3,4096);
        yes(live.extraRows()>=0 && live.extraRows()<=12,"host budget bounded");
        yes(live.optionalWorkers()>=0 && live.optionalWorkers()<=3,"host workers bounded");
        yes(live.optionalScratchBytes()>=0 && live.optionalScratchBytes()<=4096,"host scratch bounded");
        yes(!live.measured() || live.scope()!=OSMemoryPressure.Scope.UNAVAILABLE,
                "unknown host is not represented as measured");
        System.out.println("M3_OS_OPTIONAL_WORK_BUDGET_PASS checks="+checks+
                " digest="+Long.toUnsignedString(digest,16));
    }
}

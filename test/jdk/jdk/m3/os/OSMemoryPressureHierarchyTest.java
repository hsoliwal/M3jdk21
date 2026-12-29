// Copyright 2026 Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Random;

/** Read-only cgroup-v2 ancestor limits, without modifying legacy leaf PSI contracts. */
public final class OSMemoryPressureHierarchyTest {
    private OSMemoryPressureHierarchyTest() { }
    private static int assertions;
    private static void check(boolean condition, String description) {
        assertions++;
        if (!condition) throw new AssertionError("check=" + assertions + " " + description);
    }
    private static void write(Path p, String text) throws Exception { Files.writeString(p, text + "\n"); }
    private static String psi() {
        return "some avg10=3.00 avg60=2.00 avg300=1.00 total=123\n"
             + "full avg10=0.50 avg60=0.25 avg300=0.10 total=25\n";
    }
    private static OSMemoryPressure.HierarchyBudget sample(Path membership, Path root, Path host) {
        return OSMemoryPressure.sampleHierarchy(OSCapabilities.Platform.LINUX, membership, root, host);
    }
    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory("m3-os-hierarchy-");
        try {
            Path root = tmp.resolve("unified");
            Path group = root.resolve("tenant"), parent = group.resolve("job"), leaf = parent.resolve("worker");
            Files.createDirectories(leaf);
            Path membership = tmp.resolve("membership"), host = tmp.resolve("host-pressure");
            write(membership, "0::/tenant/job/worker");
            Files.writeString(leaf.resolve("memory.pressure"), psi());
            Files.writeString(host, psi());
            // The leaf is unlimited; the parent is almost full and must be observed.
            write(leaf.resolve("memory.current"), "100");
            write(leaf.resolve("memory.max"), "max");
            write(parent.resolve("memory.current"), "900");
            write(parent.resolve("memory.max"), "1000");
            write(group.resolve("memory.current"), "1000");
            write(group.resolve("memory.max"), "10000");
            var measured = sample(membership,root,host);
            check(measured.leaf().scope()==OSMemoryPressure.Scope.CGROUP_V2,"scoped PSI remains leaf-owned");
            check(!measured.leaf().hasFiniteLimit(),"legacy leaf quota unchanged");
            check(measured.complete(),"all non-root levels inspected");
            check(measured.levelsChecked()==3,"three bounded non-root levels");
            check(measured.hasFiniteConstraint(),"inherited parent finite limit");
            check(measured.minimumHeadroomBytes()==100,"parent has tightest headroom");
            check(measured.maxUsageRatio()==0.9,"parent has highest ratio");
            check(measured.leaf().some().avg10()==3.0,"leaf PSI is not parent PSI");
            // A child's own hard limit may be tighter, even when the parent is near full.
            write(leaf.resolve("memory.max"), "110");
            measured = sample(membership,root,host);
            check(measured.complete(),"all limits valid");
            check(measured.minimumHeadroomBytes()==10,"small leaf budget dominates");
            check(measured.maxUsageRatio()==(100.0/110.0),"leaf ratio dominates");
            // The absolute headroom and worst occupancy may be from distinct levels.
            write(leaf.resolve("memory.max"), "300");
            write(parent.resolve("memory.current"), "950");
            measured = sample(membership,root,host);
            check(measured.minimumHeadroomBytes()==50,"parent headroom dominates");
            check(measured.maxUsageRatio()==0.95,"parent ratio dominates");
            // Temporary usage above max is not clipped to a fictitious healthy limit.
            write(parent.resolve("memory.current"), "1150");
            measured = sample(membership,root,host);
            check(measured.minimumHeadroomBytes()==0,"over-limit headroom saturates at zero");
            check(measured.maxUsageRatio()==1.15,"over-limit ratio retained");
            // Infinite ancestors still count as observed levels, but not constraints.
            write(group.resolve("memory.max"), "max");
            write(parent.resolve("memory.max"), "max");
            write(leaf.resolve("memory.max"), "max");
            measured = sample(membership,root,host);
            check(measured.complete(),"unlimited hierarchy is fully inspected");
            check(!measured.hasFiniteConstraint(),"no fabricated quota");
            check(measured.minimumHeadroomBytes()==-1,"unknown headroom stays unknown");
            check(Double.isNaN(measured.maxUsageRatio()),"unknown ratio stays NaN");
            // Faults are explicit; one malformed ancestor cannot be silently skipped.
            write(leaf.resolve("memory.max"), "500");
            write(parent.resolve("memory.max"), "broken");
            measured = sample(membership,root,host);
            check(!measured.complete(),"malformed ancestor fails closed");
            check(measured.hasFiniteConstraint(),"known finite leaf retained as partial evidence");
            check(measured.minimumHeadroomBytes()==400,"partial minimum is labeled incomplete");
            write(parent.resolve("memory.max"), "1000");
            write(group.resolve("memory.current"), "-10");
            check(!sample(membership,root,host).complete(),"invalid ancestor current fails closed");
            write(group.resolve("memory.current"), "1000");
            // No host-wide or cross-platform sample can masquerade as scoped ancestor evidence.
            for (var platform : OSCapabilities.Platform.values()) {
                if (platform==OSCapabilities.Platform.LINUX) continue;
                var other = OSMemoryPressure.sampleHierarchy(platform,membership,root,host);
                check(other.leaf().scope()==OSMemoryPressure.Scope.UNAVAILABLE,"non-linux never inherits cgroup");
                check(!other.complete() && !other.hasFiniteConstraint(),"unprobed OS has no inherited quota");
            }
            write(membership,"0::/../../escape");
            measured=sample(membership,root,host);
            check(!measured.complete(),"escaping membership rejected");
            check(measured.leaf().scope()!=OSMemoryPressure.Scope.CGROUP_V2,"escaping membership cannot claim cgroup");
            write(membership,"0::/tenant/job/worker");
            // Thousands of pairs, validating both headroom and denominator independently.
            Random random=new Random(20261202L);
            for (int i=0;i<1600;i++) {
                long pLimit=500+random.nextInt(50000), pUsed=random.nextInt((int)pLimit+1000);
                long lLimit=500+random.nextInt(50000), lUsed=random.nextInt((int)lLimit+1000);
                write(parent.resolve("memory.max"),Long.toString(pLimit));
                write(parent.resolve("memory.current"),Long.toString(pUsed));
                write(leaf.resolve("memory.max"),Long.toString(lLimit));
                write(leaf.resolve("memory.current"),Long.toString(lUsed));
                var a=sample(membership,root,host);
                check(a.complete(),"random hierarchy valid");
                check(a.minimumHeadroomBytes()==Math.min(Math.max(0L,pLimit-pUsed),Math.max(0L,lLimit-lUsed)),"random headroom");
                check(a.maxUsageRatio()==Math.max((double)pUsed/pLimit,(double)lUsed/lLimit),"random worst usage");
            }
            // A deeper-than-budget hierarchy must never claim complete coverage.
            Path deep = root;
            StringBuilder membershipText = new StringBuilder("0::");
            for (int i=0;i<66;i++) {
                String segment="level"+i;
                membershipText.append('/').append(segment);
                deep=Files.createDirectories(deep.resolve(segment));
                write(deep.resolve("memory.current"), "3");
                write(deep.resolve("memory.max"), "10");
            }
            Files.writeString(deep.resolve("memory.pressure"),psi());
            write(membership,membershipText.toString());
            var bounded=sample(membership,root,host);
            check(bounded.leaf().scope()==OSMemoryPressure.Scope.CGROUP_V2,"deep leaf PSI still scoped");
            check(!bounded.complete() && bounded.levelsChecked()==64,"deep ancestor cap explicit");
            check(bounded.minimumHeadroomBytes()==7,"deep partial headroom retained");
            // An absolute symlink escape may not be followed by a cgroup sampler.
            write(membership,"0::/external");
            Path outside=Files.createDirectory(tmp.resolve("outside"));
            try {
                Files.createSymbolicLink(root.resolve("external"),outside);
                check(sample(membership,root,host).leaf().scope()!=OSMemoryPressure.Scope.CGROUP_V2,
                        "symlink target outside root refused");
            } catch (UnsupportedOperationException | java.nio.file.FileSystemException expected) {
                assertions++; // Platform lacks symlinks; path traversal was tested above.
            }
            System.out.println("M3_OS_HIERARCHY_PASS checks="+assertions+" independentLevels=3 fallbackSafe=true");
        } finally {
            try(var paths=Files.walk(tmp)) {for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
        }
    }
}

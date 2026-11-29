// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/** Deterministic source-built OS PSI + cgroup v2 testing with no OS-pressure assumptions. */
public final class OSMemoryPressureTest {
    private OSMemoryPressureTest() { }
    private static int checks;
    private static void check(boolean pass, String why) {
        checks++;
        if (!pass) throw new AssertionError("case=" + checks + " " + why);
    }
    private static String pressure(double some, double full, long total) {
        return "some avg10=" + some + " avg60=3.50 avg300=0.25 total=" + total + "\n"
                + "full avg10=" + full + " avg60=1.50 avg300=0.05 total=" + (total / 2) + "\n";
    }
    private static void write(Path file, String value) throws Exception { Files.writeString(file, value); }
    public static void main(String[] args) throws Exception {
        Path temp=Files.createTempDirectory("m3-os-psi-");
        try {
            Path cgroup=temp.resolve("self-cgroup"), root=temp.resolve("cgroup-root"), host=temp.resolve("host-pressure");
            Path nest=root.resolve("tenant/job");
            Files.createDirectories(nest);
            write(cgroup, "0::/tenant/job\n");
            write(nest.resolve("memory.pressure"), pressure(8.5,2.5,300000));
            write(nest.resolve("memory.current"), "4096\n");
            write(nest.resolve("memory.max"), "16384\n");
            write(host, pressure(60.0,30.0,100000));
            var s=OSMemoryPressure.sample(OSCapabilities.Platform.LINUX,cgroup,root,host);
            check(s.scope()==OSMemoryPressure.Scope.CGROUP_V2,"nested cgroup should win");
            check(s.some().avg10()==8.5 && s.full().avg10()==2.5,"cgroup psi");
            check(s.some().avg60()==3.5 && s.full().avg300()==0.05,"other windows");
            check(s.some().totalMicros()==300000L,"kernel microseconds");
            check(s.hasFiniteLimit()&&s.currentBytes()==4096&&s.limitBytes()==16384,"finite cgroup quota");
            check(s.usageRatio()==0.25,"quota utilization");
            for(var platform:OSCapabilities.Platform.values()){
                if(platform==OSCapabilities.Platform.LINUX)continue;
                Path absent=temp.resolve("absent");
                var none=OSMemoryPressure.sample(platform,absent,absent,absent);
                check(none.scope()==OSMemoryPressure.Scope.UNAVAILABLE,"not a Linux kernel-backed Java backend");
                check(!none.hasFiniteLimit()&&none.some()==null,"no fabricated PSI on another OS");
            }
            write(nest.resolve("memory.max"),"max\n");
            var unlimited=OSMemoryPressure.sample(OSCapabilities.Platform.LINUX,cgroup,root,host);
            check(unlimited.scope()==OSMemoryPressure.Scope.CGROUP_V2,"unlimited cgroup still has PSI");
            check(!unlimited.hasFiniteLimit()&&unlimited.currentBytes()==-1L,"unlimited is not host memory");
            write(nest.resolve("memory.max"),"18446744073709551615\n");
            check(!OSMemoryPressure.sample(OSCapabilities.Platform.LINUX,cgroup,root,host).hasFiniteLimit(),"overflow quota stays unknown");
            write(nest.resolve("memory.max"),"16384\n");
            write(nest.resolve("memory.current"),"20480\n");
            check(OSMemoryPressure.sample(OSCapabilities.Platform.LINUX,cgroup,root,host).usageRatio()==1.25,"temporarily above limit is not clipped");
            Files.delete(nest.resolve("memory.pressure"));
            var fall=OSMemoryPressure.sample(OSCapabilities.Platform.LINUX,cgroup,root,host);
            check(fall.scope()==OSMemoryPressure.Scope.HOST,"fallback scope must be labeled host");
            check(fall.some().avg10()==60.0,"host uses separate data");
            check(!fall.hasFiniteLimit(),"host cannot inherit cgroup quota");
            // Cgroup traversal and symlink indirection must not escape the selected cgroup root.
            write(cgroup,"0::/../../escape\n");
            check(OSMemoryPressure.sample(OSCapabilities.Platform.LINUX,cgroup,root,host).scope()==OSMemoryPressure.Scope.HOST,
                    "path escape rejected");
            write(cgroup,"0::/tenant/job\n");
            try {
                Path external=Files.createTempDirectory(temp,"outside-");
                write(external.resolve("memory.pressure"), pressure(40,20,300));
                Path link=root.resolve("link");
                Files.createSymbolicLink(link,external);
                write(cgroup,"0::/link\n");
                check(OSMemoryPressure.sample(OSCapabilities.Platform.LINUX,cgroup,root,host).scope()==OSMemoryPressure.Scope.HOST,
                        "symlink escape rejected");
                Files.delete(link);
            } catch(UnsupportedOperationException | java.nio.file.FileSystemException expected) {
                checks++; // Filesystem does not permit symlinks; traversal checks still executed.
            }
            write(cgroup,"0::/tenant/job\n");
            Path file=nest.resolve("memory.pressure");
            String[] invalid={
                "", "some avg10=1.0 avg60=0 avg300=0 total=2\n",
                "some avg10=NaN avg60=0 avg300=0 total=2\nfull avg10=0 avg60=0 avg300=0 total=1\n",
                "some avg10=101 avg60=0 avg300=0 total=2\nfull avg10=0 avg60=0 avg300=0 total=1\n",
                "some avg10=0 avg60=0 avg300=0 total=-1\nfull avg10=0 avg60=0 avg300=0 total=1\n",
                "some avg10=0 avg60=0 avg300=0 total=2\nsome avg10=0 avg60=0 avg300=0 total=1\nfull avg10=0 avg60=0 avg300=0 total=1\n",
                "some avg10=0 avg60=0 avg300=0 total=2 full avg10=0 avg60=0 avg300=0 total=1\n",
                "some avg10=0 avg10=0 avg60=0 avg300=0 total=2\nfull avg10=0 avg60=0 avg300=0 total=1\n",
                "some avg10=0 avg60=0 avg300=0 total=2\nfull avg10=0 avg60=0 avg300=0 total=18446744073709551615\n",
                "some avg10=0 avg60=0 avg300=0 total=2\nfull avg10=0 avg60=0 avg300=0 total=1\n" + "x".repeat(5000)
            };
            for(String value:invalid){
                write(file,value);
                var result=OSMemoryPressure.sample(OSCapabilities.Platform.LINUX,cgroup,root,host);
                check(result.scope()==OSMemoryPressure.Scope.HOST,"reject malformed cgroup PSI without claiming healthy: "+value.length());
            }
            Random r=new Random(20261129);
            for(int i=0;i<20_000;i++){
                double some=r.nextInt(10001)/100.0, full=r.nextInt(10001)/100.0;
                long total=r.nextInt(1_000_000);
                write(file,pressure(some,full,total));
                var v=OSMemoryPressure.sample(OSCapabilities.Platform.LINUX,cgroup,root,host);
                check(v.scope()==OSMemoryPressure.Scope.CGROUP_V2,"random source");
                check(v.some().avg10()==some && v.full().avg10()==full,"PSI exact decimal");
                check(v.some().totalMicros()==total && v.full().totalMicros()==total/2,"microsecond count");
                check(v.hasFiniteLimit() && v.currentBytes()==20480 && v.limitBytes()==16384,"quota stable");
                check(v.usageRatio()==1.25,"ratio not silently clamped");
            }
            // Real host may not expose PSI or cgroup metrics; never synthesize a healthy sample.
            var live=OSMemoryPressure.sample();
            check(live.scope()!=null && (live.scope()!=OSMemoryPressure.Scope.UNAVAILABLE || live.some()==null),
                    "host is explicitly measured or unavailable");
            System.out.println("M3_OS_MEMORY_PRESSURE_PASS checks="+checks+" host="+live.scope());
        } finally {
            try (var walk=Files.walk(temp)) {
                for(Path p:walk.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(p);
            }
        }
    }
}

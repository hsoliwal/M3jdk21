// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Random;

/** Focused, source-sealed cgroup-v2 memory.high/events.local contract. */
public final class OSMemoryReclaimSmokeTest {
    private OSMemoryReclaimSmokeTest() { }
    private static int checks;
    private static void ok(boolean yes) { checks++; if (!yes) throw new AssertionError("check="+checks); }
    private static void put(Path path, String value) throws Exception { Files.writeString(path, value); }
    private static OSMemoryPressure.ReclaimSnapshot get(Path root, Path member) {
        return OSMemoryPressure.sampleLocalReclaim(OSCapabilities.Platform.LINUX, member, root);
    }
    private static void unavailable(OSMemoryPressure.ReclaimSnapshot s) {
        ok(s.scope()==OSMemoryPressure.Scope.UNAVAILABLE);
        ok(s.events()==null && !s.hasFiniteHigh() && s.highHeadroomBytes()==-1);
    }
    public static void main(String[] args) throws Exception {
        Path temp=Files.createTempDirectory("m3-local-reclaim-");
        try {
            Path root=Files.createDirectories(temp.resolve("root"));
            Path leaf=Files.createDirectories(root.resolve("team/worker"));
            Path member=temp.resolve("member"), events=leaf.resolve("memory.events.local");
            Path current=leaf.resolve("memory.current"), high=leaf.resolve("memory.high");
            put(member,"0::/team/worker\n");
            put(events,"low 1\nhigh 2\nmax 3\noom 4\noom_kill 5\noom_group_kill 6\n");
            put(current,"900\n");put(high,"1000\n");
            var s=get(root,member);
            ok(s.scope()==OSMemoryPressure.Scope.CGROUP_V2 && s.highHeadroomBytes()==100);
            ok(s.events().low()==1 && s.events().high()==2 && s.events().max()==3
                    && s.events().oom()==4 && s.events().oomKill()==5 && s.events().oomGroupKill()==6);
            put(leaf.resolve("memory.events"),"low 1\nhigh 999\nmax 3\noom 4\noom_kill 5\n");
            ok(get(root,member).events().high()==2); // not hierarchical counts
            put(high,"max\n");
            ok(!get(root,member).hasFiniteHigh() && get(root,member).highHeadroomBytes()==-1);
            put(high,"500\n");
            ok(get(root,member).highHeadroomBytes()==0);
            put(events,"low 1\nhigh 2\nmax 3\noom 4\noom_kill 5\nsock_throttled 23\n");
            ok(get(root,member).events().oomGroupKill()==-1); // optional older kernel field
            for (var platform : OSCapabilities.Platform.values()) {
                if (platform!=OSCapabilities.Platform.LINUX)
                    unavailable(OSMemoryPressure.sampleLocalReclaim(platform,member,root));
            }
            String good="low 1\nhigh 2\nmax 3\noom 4\noom_kill 5\n";
            for (String bad : new String[]{"", "low 1\nhigh 2\n", good+"high 2\n",
                    good.replace("oom 4","oom -1"),good.replace("max 3","max NaN"),
                    good.replace("high 2","high 2 extra"),good+"x".repeat(5000)}) {
                put(events,bad);unavailable(get(root,member));
            }
            put(events,good);put(high,"invalid\n");unavailable(get(root,member));
            put(high,"1000\n");put(member,"0::/../../escape\n");unavailable(get(root,member));
            put(member,"0::/team/worker\n");
            Random rnd=new Random(20261202L);
            for(int i=0;i<1000;i++) {
                long u=rnd.nextInt(1_100_000),h=1+rnd.nextInt(1_000_000),n=rnd.nextInt(1_000_000);
                put(current,u+"\n");put(high,h+"\n");
                put(events,"low 0\nhigh "+n+"\nmax 0\noom 0\noom_kill 0\n");
                var r=get(root,member);
                ok(r.scope()==OSMemoryPressure.Scope.CGROUP_V2);
                ok(r.events().high()==n && r.events().oomGroupKill()==-1);
                ok(r.currentBytes()==u && r.highBytes()==h);
                ok(r.highHeadroomBytes()==Math.max(0,h-u));
            }
            var live=OSMemoryPressure.sampleLocalReclaim();
            ok(live.scope()==OSMemoryPressure.Scope.CGROUP_V2
                    || live.scope()==OSMemoryPressure.Scope.UNAVAILABLE);
            System.out.println("M3_OS_LOCAL_RECLAIM_SMOKE_PASS checks="+checks);
        } finally {
            try(var paths=Files.walk(temp)) {
                for (var p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}

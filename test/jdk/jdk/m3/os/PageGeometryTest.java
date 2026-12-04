// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.os;

import java.util.Random;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;

/** JDK 21 page geometry oracle, including Android 16-KiB and overflow cases. */
public final class PageGeometryTest {
    private PageGeometryTest() { }
    private static long checks;
    private static void yes(boolean value, String why) {
        checks++;
        if (!value) throw new AssertionError("case " + checks + ": " + why);
    }
    private static void invalid(Runnable operation, String why) {
        try { operation.run(); }
        catch (IllegalArgumentException expected) { checks++; return; }
        throw new AssertionError("missing IllegalArgumentException: " + why);
    }
    private static void overflow(Runnable operation, String why) {
        try { operation.run(); }
        catch (ArithmeticException expected) { checks++; return; }
        throw new AssertionError("missing ArithmeticException: " + why);
    }
    private static OSCapabilities.KernelProbe stub(boolean ready, int pages) {
        return new OSCapabilities.KernelProbe() {
            public boolean ready() { return ready; }
            public int pageSize() { return pages; }
            public int probe(int id) { return 1 | (38 << 8); }
        };
    }
    private static void platformIsolation() {
        var unknown=OSCapabilities.inspect("Android", "ART", "Android", stub(true,16384));
        yes(unknown.platform()==OSCapabilities.Platform.ANDROID, "Android classification");
        yes(PageGeometry.measured(unknown).isEmpty(), "Android native probe remains unqualified");
        var win=OSCapabilities.inspect("Windows 11", "HotSpot", "", stub(false,65536));
        yes(PageGeometry.measured(win).isEmpty(), "unloaded Windows is not measured");
        var noNative=OSCapabilities.inspect("Linux", "HotSpot", "", stub(false,4096));
        yes(PageGeometry.measured(noNative).isEmpty(), "unloaded Linux is not measured");
        var malformed=OSCapabilities.inspect("Linux", "HotSpot", "", stub(true,6000));
        yes(PageGeometry.measured(malformed).isEmpty(), "invalid page size rejected");
        for(int size:new int[]{512,4096,16384,65536,1048576}){
            var linux=OSCapabilities.inspect("Linux", "HotSpot", "", stub(true,size));
            var geometry=PageGeometry.measured(linux);
            yes(geometry.isPresent(), "valid probed size");
            yes(geometry.orElseThrow().pageBytes()==size, "retained probed size");
        }
        var host=PageGeometry.measured(OSCapabilities.current());
        yes(host.isPresent() == (OSCapabilities.current().nativeLoaded() &&
                OSCapabilities.current().pageSizeBytes()!=0), "host measurement only");
        if(host.isPresent())yes(host.orElseThrow().pageBytes()==OSCapabilities.current().pageSizeBytes(),
                "measured host agrees with snapshot");
        try { PageGeometry.measured(null); throw new AssertionError("null snapshot admitted"); }
        catch (NullPointerException expected) { checks++; }
    }
    private static void realReadOnlyMapping() throws Exception {
        var host = OSCapabilities.current();
        var measured = PageGeometry.measured(host);
        if (measured.isEmpty() || host.mappingOffsetGranularityBytes() == 0) return;
        PageGeometry geometry = measured.orElseThrow();
        Path path = Files.createTempFile("m3-page-geometry-", ".bin");
        boolean deleteOnClose = false;
        try {
            int length = geometry.pageBytes() * 3 + 31;
            byte[] bytes = new byte[length];
            for (int i=0; i<bytes.length; i++) bytes[i]=(byte)(i*31+7);
            Files.write(path,bytes);
            try (FileChannel file = FileChannel.open(path, StandardOpenOption.READ,
                    StandardOpenOption.DELETE_ON_CLOSE)) {
                // On Windows the mapping may retain the file beyond channel.close().
                deleteOnClose = true;
                long[][] ranges={{1,1},{geometry.pageBytes()-1,2},
                        {geometry.pageBytes()+11,121},{length-17,17}};
                for(long[] range:ranges){
                    PageGeometry.MappingWindow window = geometry.planWindow(
                            range[0],range[1],host.mappingOffsetGranularityBytes());
                    // Only map the requested file-backed span, never the rounded virtual span.
                    var mapping=file.map(FileChannel.MapMode.READ_ONLY,
                            window.alignedFileOffset(),window.mapBytes());
                    yes(mapping.isReadOnly(),"read-only mapping retained");
                    for(int i=0;i<range[1];i++) {
                        yes(mapping.get(window.viewOffsetBytes()+i)==bytes[(int)range[0]+i],
                                "actual mmap-backed byte parity");
                    }
                }
            }
        } finally {
            if (!deleteOnClose) Files.deleteIfExists(path);
        }
    }
    private static void cases() {
        Random random = new Random(0x73AB5CEAL);
        for(int page:new int[]{512,4096,16384,65536,1048576}){
            PageGeometry g=PageGeometry.forPlanning(page);
            yes(g.pageBytes()==page,"page size");
            for(int i=0;i<25_000;i++){
                long offset=Math.abs(random.nextLong() % 9_000_000_000_000L);
                long length=1+Math.abs(random.nextLong() % 20_000_000L);
                int granularity = i % 2 == 0 ? page :
                        (page <= (1 << 26) ? page * 16 : page);
                var window=g.planWindow(offset,length,granularity);
                long base=window.alignedFileOffset();
                int delta=window.viewOffsetBytes();
                long mapBytes=window.mapBytes();
                long span=window.pageSpanBytes();
                yes(g.isPageAligned(base),"page-aligned mapped position");
                yes(base % granularity == 0,"mapping-granularity aligned position");
                yes(g.alignDown(offset)>=base && g.alignDown(offset)-base<granularity,"pageDown vs mapBase");
                yes(delta==(int)(offset % granularity),"mapping granularity delta");
                yes(delta>=0 && delta<granularity,"delta bounded");
                yes(window.requestedBytes()==length,"logical length");
                yes(base+delta==offset,"logical offset reconstructs");
                yes(mapBytes==(long)delta+length,"mapped byte count");
                yes(base+mapBytes==offset+length,"logical end reconstructs");
                yes(span>=mapBytes && span-mapBytes<page,"bounded tail slack");
                yes(g.isPageAligned(span),"virtual span page multiple");
                yes(g.alignUp(offset+length)==base+span,"rounded end");
                yes(g.logicalPageIndex(offset)==offset/page,"logical page index");
            }
            yes(g.alignDown(0)==0 && g.alignUp(0)==0,"zero offset");
            yes(g.alignUp(page)==page && g.alignDown(page)==page,"page-aligned unchanged");
            yes(g.alignDown(page-1)==0 && g.alignUp(page-1)==page,"boundary");
            yes(g.planWindow(page-1,1,page).pageSpanBytes()==page,"single last-page byte");
            yes(g.planWindow(page-1,2,page).pageSpanBytes()==2L*page,"cross page");
            invalid(()->g.planWindow(0,1,page/2),"alignment below page");
            invalid(()->g.planWindow(0,1,page+1),"nonpower alignment");
            invalid(()->g.planWindow(0,1,0),"zero alignment");
            invalid(()->g.alignDown(-1),"negative alignment");
            invalid(()->g.alignUp(-1),"negative up alignment");
            invalid(()->g.isPageAligned(-1),"negative query");
            invalid(()->g.offsetInPage(-1),"negative byte position");
            invalid(()->g.logicalPageIndex(-1),"negative page index");
            invalid(()->g.planWindow(-1,1,page),"negative map position");
            invalid(()->g.planWindow(0,0,page),"empty native map");
            invalid(()->g.planWindow(0,-1,page),"negative native map");
            overflow(()->g.planWindow(Long.MAX_VALUE,1,page),"end overflow");
            overflow(()->g.planWindow(1,Long.MAX_VALUE,page),"length overflow");
            overflow(()->g.alignUp(Long.MAX_VALUE),"round-up overflow");
            overflow(()->g.planWindow(Long.MAX_VALUE-page+1,1,page),"rounded absolute span overflow");
        }
        // Windows memory pages can be 4 KiB while file-mapping offsets must
        // align to 64 KiB. Explicit granularity prevents 4-KiB-only plans.
        var windows = PageGeometry.forPlanning(4096).planWindow(65535,2,65536);
        yes(windows.alignedFileOffset()==0,"windows granularity start");
        yes(windows.viewOffsetBytes()==65535,"windows page/granularity distinction");
        yes(windows.mapBytes()==65537,"windows native mapping byte count");
        yes(windows.pageSpanBytes()==69632,"windows page coverage");
        for(int invalidPage:new int[]{-1,0,1,2,511,513,6000,1048577,Integer.MAX_VALUE})
            invalid(()->PageGeometry.forPlanning(invalidPage),"invalid pageBytes");
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=0)throw new IllegalArgumentException("unexpected arguments");
        platformIsolation();
        cases();
        realReadOnlyMapping();
        System.out.printf("M3_PAGE_GEOMETRY_JAVA21_PASS checks=%d measuredOnly=true%n",checks);
    }
}

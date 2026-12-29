// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.viewport;

import java.lang.reflect.Field;
import java.util.Random;

/** Deterministic array ownership, visible-row, zero-visible and large-index proof. */
public final class M3ViewportOverscanProof {
    private static long checks;
    private static long digest=0x7b45c306d6fca329L;
    private static void yes(boolean truth,String why){checks++;if(!truth)throw new AssertionError(checks+": "+why);}
    private static void frame(long x){digest=Long.rotateLeft(digest^x*0x9e3779b97f4a7c15L,11)*0xc2b2ae3d27d4eb4fL;}
    private static void rejects(Runnable work){try{work.run();throw new AssertionError("negative accepted");}
        catch(IllegalArgumentException expected){checks++;}}
    private static Object field(M3ViewportSnapshot obj,String name)throws Exception{
        Field f=obj.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(obj);
    }
    private static void checkRows(M3ViewportSnapshot original,M3ViewportSnapshot next,int budget)throws Exception{
        int extra=original.rowCount()-original.visibleCount();
        int expectExtra=Math.min(extra,budget);
        yes(next.rowCount()==original.visibleCount()+expectExtra,"row count");
        yes(next.modelVersion()==original.modelVersion(),"model version");
        yes(next.visibleCount()==original.visibleCount(),"visible count");
        int start=(int)(next.firstLogicalRow()-original.firstLogicalRow());
        yes(start>=0 && start+next.rowCount()<=original.rowCount(),"stable contiguous window");
        yes(next.visibleOffset()==original.visibleOffset()-start,"original visible index stable");
        for(int i=0;i<next.rowCount();i++){
            yes(next.logicalId(i)==original.logicalId(start+i),"logical id");
            yes(next.topPixel(i)==original.topPixel(start+i),"pixel absolute");
            yes(next.height(i)==original.height(start+i),"height");
            yes(next.stateMask(i)==original.stateMask(start+i),"mask");
            frame(next.logicalId(i));frame(next.topPixel(i));frame(next.stateMask(i));
        }
        if(budget>=extra){yes(next==original,"no-op zero allocation");}
        else {yes(next!=original,"trim creates independent snapshot");
            for(String name:new String[]{"logicalIds","topPixels","heights","stateMasks"})
                yes(field(next,name)!=field(original,name),"no alias of "+name);
        }
        long[] ids=new long[next.rowCount()+1],states=new long[next.rowCount()+1];
        int[] pixels=new int[next.rowCount()+1],heights=new int[next.rowCount()+1];
        next.copyRows(0,next.rowCount(),ids,pixels,heights,states,1);
        for(int i=0;i<next.rowCount();i++)yes(ids[i+1]==next.logicalId(i) &&
                pixels[i+1]==next.topPixel(i) && states[i+1]==next.stateMask(i),"copyRows unchanged");
        if(next.rowCount()>0){ids[1]=99;yes(next.logicalId(0)!=99 || original.logicalId(start)==99,
                "caller copy not retained");}
    }
    public static void main(String[]args)throws Exception{
        var empty=new M3ViewportSnapshot(0,3,0,0,new long[0],new int[0],new int[0],new long[0]);
        yes(empty.compactOverscan(0)==empty,"already empty identity");
        rejects(()->empty.compactOverscan(-1));
        var end=new M3ViewportSnapshot(0,Long.MAX_VALUE-3,1,1,
                new long[]{4,5,6},new int[]{-1,0,1},new int[]{1,1,1},new long[]{0,7,8});
        checkRows(end,end.compactOverscan(0),0);
        var noVisible=new M3ViewportSnapshot(10,100,2,0,
                new long[]{5,6,7,8},new int[]{1,2,3,4},new int[]{1,1,1,1},new long[]{0,1,2,3});
        checkRows(noVisible,noVisible.compactOverscan(0),0);
        yes(noVisible.compactOverscan(0).firstLogicalRow()==102,"zero-visible start convention");
        Random r=new Random(21122026L);
        for(int pass=0;pass<13_000;pass++){
            int total=r.nextInt(120),before=r.nextInt(total+1),visible=r.nextInt(total-before+1);
            int budget=r.nextInt(total+15);
            long[] ids=new long[total],states=new long[total];
            int[] tops=new int[total],heights=new int[total];
            for(int i=0;i<total;i++){
                ids[i]=r.nextLong();states[i]=r.nextLong();
                tops[i]=r.nextInt();heights[i]=r.nextInt(25);
            }
            long first=pass%13==0?Long.MAX_VALUE-total:10000000L;
            M3ViewportSnapshot original=new M3ViewportSnapshot(pass,first,before,visible,ids,tops,heights,states);
            M3ViewportSnapshot result=original.compactOverscan(budget);
            checkRows(original,result,budget);
            if(total>0){ids[0]=42;states[0]=99;tops[0]=42;heights[0]=3;
                yes(original.logicalId(0)!=42 || result.rowCount()==0 || original.logicalId(0)==result.logicalId(0),
                        "input detached");}
        }
        System.out.println("M3_VIEWPORT_OVERSCAN_PASS checks="+checks+
                " digest="+Long.toUnsignedString(digest,16));
    }
}

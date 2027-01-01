// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary Independent partial-flow and edge-admission fixes must compose
 * @modules jdk.m3.collections/jdk.m3.collections.graph
 * @run main LongMinCostFlowConvergenceTest
 */
import java.util.Random;
import jdk.m3.collections.graph.LongMinCostFlow;
public class LongMinCostFlowConvergenceTest {
    public static void main(String[] args) {
        int checks=0;
        for(int size=0;size<32;size++) {
            LongMinCostFlow f=new LongMinCostFlow(2,size);
            for(int j=0;j<size;j++) f.addEdge(0,1,0L,j);
            int e=f.residualEdgeCount(); long bytes=f.payloadBytes();
            try { f.addEdge(0,1,1,Long.MIN_VALUE); throw new AssertionError("accepted bad reverse cost"); }
            catch(ArithmeticException expected) {}
            if(f.residualEdgeCount()!=e || f.payloadBytes()!=bytes) throw new AssertionError("refused edge mutated graph");
            checks++;
            f.addEdge(0,1,1L,1L);
            f.addEdge(0,1,5L,Long.MAX_VALUE/2);
            try { f.minCostFlow(0,1,6L); throw new AssertionError("accepted bad total cost"); }
            catch(ArithmeticException expected) {}
            if(!f.minCostFlow(0,1,1L).equals(new LongMinCostFlow.Result(1L,1L))) throw new AssertionError("refused flow consumed edge");
            checks++;
        }
        Random rnd=new Random(20261227L);
        for(int i=0;i<2048;i++) {
            int cap=rnd.nextInt(10)+1, cost=rnd.nextInt(50), ask=rnd.nextInt(15);
            LongMinCostFlow f=new LongMinCostFlow(2,0);
            try {f.addEdge(0,1,1L,Long.MIN_VALUE);throw new AssertionError("accepted");}
            catch(ArithmeticException expected){}
            f.addEdge(0,1,cap,cost);
            int n=Math.min(cap,ask);
            if(!f.minCostFlow(0,1,ask).equals(new LongMinCostFlow.Result(n,(long)n*cost))) throw new AssertionError("random "+i);
            checks++;
        }
        System.out.println("checks="+checks);
    }
}

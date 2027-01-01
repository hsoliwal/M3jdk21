/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation. Oracle designates this
 * particular file as subject to the "Classpath" exception as provided
 * by Oracle in the LICENSE file that accompanied this code.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */
/*
 * @test
 * @summary M3AST bounded dynamic int DAG previews use the real built-in plugin,
 *          preserve ordinary compiler output and memoize identical session inputs.
 * @run main/othervm M3InterpretInputsTest
 */
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;

public final class M3InterpretInputsTest {
    private static final String NO = "-";
    private record Case(String name,String source,String args,String expected,String oracle,
        boolean compileError,boolean old) {}
    private static Case c(String name,String method,String extra,String args,String expected,
        String oracle) {
        return new Case(name,"package demo;\npublic final class Example { "+method+" "+extra+" }\n",
                args,expected,oracle,false,false);
    }
    private static List<Case> suite() {
        return List.of(
            c("dag_before",("public static int calculate(int x,int y){return twic" +
                "e(x)+twice(y)+twice(x);}"),
                    "static int twice(int a){return a*2;}","1,2;3,4;1,2","VALUE,VALUE,VALUE",
                        "8,20,8"),
            c("dag_after",("public static int calculate(int x,int y){return twic" +
                "e(x)+twice(y)+twice(x);}"),
                    "static int twice(int a){return a*3;}","1,2;3,4;1,2","VALUE,VALUE,VALUE",
                        "12,30,12"),
            c("short_circuit",("public static boolean calculate(int x,int y){return " +
                "x!=0&&divide(y)>0;}"),
                    "static int divide(int a){return 10/a;}","0,0;1,2;1,0;0,0",
                        "VALUE,VALUE,ARITHMETIC_OR_UNSUPPORTED_RESULT,VALUE",
                        "false,true,ARITHMETIC,false"),
            c("conditional","public static int calculate(int x,int y){return x>0?divide(y):0;}",
                    "static int divide(int a){return 100/a;}","0,0;1,4;1,0;0,0",
                        "VALUE,VALUE,ARITHMETIC_OR_UNSUPPORTED_RESULT,VALUE","0,25,ARITHMETIC,0"),
            c("overflow_shift","public static int calculate(int x,int y){return (x+1)<<y;}",
                    "","2147483647,0;-2,33;9,-1","VALUE,VALUE,VALUE","-2147483648,-2,0"),
            c("unary","public static int calculate(int x,int y){return -x+~y;}",
                    "","1,2;-2147483648,0;1,2","VALUE,VALUE,VALUE","-4,2147483647,-4"),
            c("boolean_bits","public static boolean calculate(int x,int y){return (x>0)^(y==0);}",
                    "","1,0;-1,0;0,1","VALUE,VALUE,VALUE","false,true,false"),
            c("nested_dag","public static int calculate(int x){return a(x)+b(x);}",
                    ("static int a(int x){return x+1;} static int b(int x)" +
                        "{return a(x)*2;}"),"5;6;5","VALUE,VALUE,VALUE","18,21,18"),
            c("external","public static int calculate(int x){return Math.abs(x);}","","1",
                "UNSUPPORTED_CALL",NO),
            c("untaken_external",
                "public static int calculate(int x){return x==0?0:Math.abs(x);}","","0",
                "UNSUPPORTED_CALL",NO),
            c("recursion",("public static int calculate(int x){return x==0?0:cal" +
                "culate(x-1);}"),"","0","RECURSIVE_CALL_GRAPH",NO),
            c("mutual_cycle","public static int calculate(int x){return helper(x);}",
                    "static int helper(int x){return calculate(x);}","0","RECURSIVE_CALL_GRAPH",NO),
            c("overload","public static int calculate(int x){return helper(x);}",
                    ("static int helper(int x){return x;} static int helpe" +
                        "r(long x){return 0;}"),"1","AMBIGUOUS_METHOD",NO),
            c("parameter","public static long calculate(long x){return x;}","","1",
                "UNSUPPORTED_SIGNATURE_OR_BODY",NO),
            c("static_state","public static int calculate(int x){return x+1;}",
                    ("static { try { java.nio.file.Files.writeString(java." +
                        "nio.file.Path.of(\"UNEXPECTED_INTERPRETER_EXECUTION" +
                        "\"),\"bad\"); } catch(Exception e){throw new Runtime" +
                        "Exception(e);}}"),"1","UNSUPPORTED_STATIC_STATE",NO),
            c("multi_statement","public static int calculate(int x){int y=x;return y;}","","1",
                "UNSUPPORTED_SIGNATURE_OR_BODY",NO),
            c("external_unqualified",
                "public static int calculate(int x){return identityHashCode(x);}","","1",
                "ERROR",NO),
            c("arity","public static int calculate(int x){return x+1;}","","1,2;3",
                "ARGUMENT_ARITY,VALUE",NO),
            c("compound","public static int calculate(int x){return ++x;}","","0",
                "UNSUPPORTED_EXPRESSION",NO),
            new Case("flow_error",("package demo; public class Example {public static in" +
                "t calculate(int x){return x;} static int broken(){}}" + "\n"),
                    "1","ERROR",NO,true,false),
            new Case("legacy_constant",("package demo; public class Example {public static in" +
                "t calculate(){return (2+3)*4;}}\n"),
                    "", "VALUE","20",false,true),
            new Case("malformed",("package demo; public class Example {public static in" +
                "t calculate(int x){return x;}}\n"),
                    "01","MALFORMED",NO,false,false)
        );
    }
    private record Compilation(boolean ok,String output,String diagnostic) {}
    private static Compilation compile(Path source,Path out,String plugin) throws Exception {
        Files.createDirectories(out);
        var java=ToolProvider.getSystemJavaCompiler();
        var diagnostics=new DiagnosticCollector<JavaFileObject>();
        var options=new ArrayList<>(List.of("--release","21","-encoding","UTF-8","-proc:none",
            "-d",out.toString()));
        if(plugin!=null) options.add(plugin);
        PrintStream previous=System.out;
        ByteArrayOutputStream captured=new ByteArrayOutputStream();
        boolean ok=false;String failure="";
        try(var stream=new PrintStream(captured,true,StandardCharsets.UTF_8);
            var fm=java.getStandardFileManager(diagnostics,Locale.ROOT,StandardCharsets.UTF_8)) {
            System.setOut(stream);
            var task=java.getTask(null,fm,diagnostics,options,null,fm.getJavaFileObjects(source));
            try {ok=task.call();} catch(RuntimeException ex) {failure=ex.toString();}
        } finally { System.setOut(previous); }
        return new Compilation(ok,captured.toString(StandardCharsets.UTF_8),
            diagnostics.getDiagnostics().toString()+failure);
    }
    private static String sha(byte[] data)throws Exception{return HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(data));}
    private static Map<String,String> artifact(Path path)throws Exception {
        var map=new TreeMap<String,String>();
        try(var walk=Files.walk(path)){
            for(Path p:walk.filter(x->x.toString().endsWith(".class")).toList())
                map.put(path.relativize(p).toString(),sha(Files.readAllBytes(p)));
        }
        return map;
    }
    private static int checks;
    private static void check(boolean condition,String label){if(!condition)throw new
        AssertionError(label);checks++;System.out.println("PASS "+label);}
    private static final Pattern
        RESULT=Pattern.compile(("M3_INTERPRET_INPUT_V1 mode=advisory-pure-int-dag tar" +
        "get=demo.Example#calculate input=(\\S+) disposition=" +
        "(\\S+) sourceUtf16Sha256=(\\S+) kindBits=(\\S+) eval" +
        "uated=(\\d+) reused=(\\d+) steps=(\\d+)"));
    private static final Pattern
        SUMMARY=Pattern.compile(("M3_INTERPRET_INPUT_SUMMARY_V1 target=demo.Example#ca" +
        "lculate compilerContextId=(\\S+) methods=(\\d+) eval" +
        "uated=(\\d+) reused=(\\d+) steps=(\\d+)"));
    private static String runtime(Path classes,String args,boolean legacy)throws Exception {
        List<String> result=new ArrayList<>();
        try(var loader=new URLClassLoader(new java.net.URL[]{classes.toUri().toURL()},
            ClassLoader.getPlatformClassLoader())){
            Class<?> cls=loader.loadClass("demo.Example");
            for(String values:legacy?List.of(""):Arrays.asList(args.split(";"))){
                String[] parts=legacy?new String[0]:values.split(",");
                Class<?>[] parameters=new Class<?>[parts.length];Arrays.fill(parameters,int.class);
                Object[] supplied=new Object[parts.length];for(int i=0;i<parts.length;
                    i++)supplied[i]=Integer.valueOf(parts[i]);
                try{result.add(cls.getMethod("calculate",parameters).invoke(null,
                    supplied).toString());}
                catch(InvocationTargetException e){if(e.getCause() instanceof
                    ArithmeticException)result.add("ARITHMETIC");else throw e;}
            }
        }
        return String.join(",",result);
    }
    private static String value(String bits) {
        if(bits.startsWith("INT:"))return Integer.toString((int)Long.parseUnsignedLong(bits.
            substring(4),16));
        if(bits.startsWith("BOOLEAN:"))return Boolean.toString(Long.parseUnsignedLong(bits.
            substring(8),16)!=0);
        return bits;
    }
    public static void main(String[] args)throws Exception {
        var descriptor=ModuleLayer.boot().findModule("jdk.compiler").orElseThrow().getDescriptor();
        check(descriptor.provides().stream().anyMatch(p->p.service().equals(
            "com.sun.source.util.Plugin")
                && p.providers().contains("com.sun.tools.javac.m3.M3ASTPC")),
                    "real built-in provider in module descriptor");
        check(descriptor.uses().contains("com.sun.source.util.M3AST$Consumer"),
                "real compiler module declares consumer service");
        if (args.length==0) {
            Path work=Files.createTempDirectory(Path.of("."), "m3-int-owner-");
            run("stock",work);
            run("candidate",work);
        } else {
            if(args.length!=2 || !(args[0].equals("stock") || args[0].equals("candidate")))
                throw new IllegalArgumentException("expected stock|candidate work-directory");
            run(args[0],Path.of(args[1]));
        }
    }
    private static void run(String mode,Path work)throws Exception {
        boolean stock=mode.equals("stock");work=work.toAbsolutePath();
        boolean legacyMarker=false;String beforeSeal=null,beforeContext=null;
        Map<String,String> beforeBytes=null;
        for(Case c:suite()){
            Path folder=work.resolve(c.name());Files.createDirectories(folder);
            Path source=folder.resolve("Example.java"),clean=folder.resolve("stock"),
                plain=folder.resolve("plain"),preview=folder.resolve("preview");
            boolean ordinaryError=c.compileError()||c.expected().equals("ERROR");
            if(stock){
                Files.writeString(source,c.source());
                var compilation=compile(source,clean,null);
                check(compilation.ok()!=ordinaryError,c.name()+" stock status");
                if(!ordinaryError&&!c.oracle().equals(NO))
                    check(runtime(clean,c.args(),c.old()).equals(c.oracle()),
                        c.name()+" stock actual runtime oracle");
                continue;
            }
            var off=compile(source,plain,null);
            check(off.ok()!=ordinaryError && !off.output().contains("M3_INTERPRET_"),
                c.name()+" opt-out stock status/no preview");
            if(!ordinaryError)check(artifact(clean).equals(artifact(plain)),
                c.name()+" opt-out class bytes");
            String plugin="-Xplugin:M3AST interpret=demo.Example#calculate"+(c.old()?"":
                " interpretArgs="+c.args());
            var on=compile(source,preview,plugin);
            System.out.print(on.output());
            boolean malformed=c.expected().equals("MALFORMED");
            check(on.ok()!= (ordinaryError||malformed),c.name()+" opt-in compiler exit: "+on.
                diagnostic());
            if(ordinaryError||malformed){
                check(!on.output().contains("M3_INTERPRET_"),c.name()+
                    " erroneous compiler/gate no receipt");
                if(malformed)check(on.diagnostic().contains("canonical signed ints"),
                    c.name()+" explicit malformed-input reason");
                continue;
            }
            check(artifact(clean).equals(artifact(preview)),c.name()+" opt-in stock class bytes");
            if(c.old()){
                check(on.output().contains("M3_INTERPRET_PREVIEW_V1")&&on.output().contains(
                    "kindBits=INT:0000000000000014"),"prior constant option unchanged");
                legacyMarker=true;continue;
            }
            Matcher result=RESULT.matcher(on.output());
            List<String> statuses=new ArrayList<>(),values=new ArrayList<>(),
                inputText=new ArrayList<>();
            String seal=null;
            while(result.find()){
                inputText.add(result.group(1));statuses.add(result.group(2));seal=result.group(3);
                if(result.group(2).equals("VALUE")){
                    check(seal.equals(sha(c.source().getBytes(StandardCharsets.UTF_16BE))),
                        c.name()+" exact parser seal");
                    values.add(value(result.group(4)));
                }else{
                    check(result.group(4).equals("-"),c.name()+" refused row no value");
                    values.add(result.group(2).equals("ARITHMETIC_OR_UNSUPPORTED_RESULT")?
                        "ARITHMETIC":"-");
                }
            }
            check(String.join(",",statuses).equals(c.expected()),c.name()+
                " typed row dispositions "+statuses);
            check(String.join(";",inputText).equals(c.args()),c.name()+" ordered exact input rows");
            if(!c.oracle().equals(NO)) {
                check(String.join(",",values).equals(c.oracle()),c.name()+
                    " preview equals stock oracle");
                check(runtime(preview,c.args(),false).equals(c.oracle()),
                    c.name()+" compiled runtime equals stock");
            }
            Matcher s=SUMMARY.matcher(on.output());check(s.find(),c.name()+
                " compiler context/work receipt");
            if(c.name().equals("dag_before")||c.name().equals("dag_after")){
                check(s.group(2).equals("2")&&s.group(3).equals("6")&&s.group(4).equals("3"),
                        c.name()+" exact root/helper evaluations and memo reuse");
                if(beforeSeal==null){beforeSeal=seal;beforeContext=s.group(1);
                    beforeBytes=artifact(preview);}
                else check(!beforeSeal.equals(seal)&&!beforeContext.equals(s.group(1))&&!
                    beforeBytes.equals(artifact(preview)),
                        ("edited helper invalidates whole source/context/artif" +
                            "act; no cross-generation memo"));
            }
            if(c.name().equals("nested_dag"))
                check(s.group(2).equals("3")&&Integer.parseInt(s.group(4))>=3,
                    "shared exact same-class helper memo");
            check(!Files.exists(Path.of("UNEXPECTED_INTERPRETER_EXECUTION")),
                "no class initialization executed in preview");
        }
        if(!stock)check(legacyMarker,"prior preview exercised");
        System.out.println("RESULT mode="+mode+" checks="+checks+" fixtures="+suite().size());
    }
}

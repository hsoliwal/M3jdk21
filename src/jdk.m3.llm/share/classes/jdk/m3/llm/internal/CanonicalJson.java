// Modified for M3JDK: attributed package relocation and product module integration.
// Derivation: EXECUTED_CANONICAL_JSON_CORRECTION_WITH_COPYRIGHT_METADATA; see SOURCE_PROVENANCE.tsv.
// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.llm.internal;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Deterministic JSON codec for M3 receipts; maps are emitted in UTF-16 key order, the order of
 * {@link String#compareTo(String)} and of the JavaScript side. */
public final class CanonicalJson {
    private static final int MAX_DEPTH = 1_000;
    private static final Pattern NUMBER =
            Pattern.compile("-?(?:0|[1-9][0-9]*+)(?:\\.[0-9]++)?(?:[eE][-+]?[0-9]++)?");

    private CanonicalJson() {}
    public static byte[] bytes(Object value) { return (string(value) + "\n").getBytes(StandardCharsets.UTF_8); }
    public static String string(Object value) { StringBuilder out=new StringBuilder(); write(value,out); return out.toString(); }
    public static Object parse(String json) { Parser p=new Parser(json); Object v=p.value(); p.ws(); if(!p.end()) throw new M3ContractException("trailing JSON data"); return v; }
    private static void write(Object v, StringBuilder out) {
        if (v==null) { out.append("null"); return; }
        if (v instanceof String s) { quote(s,out); return; }
        if (v instanceof Boolean || v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) { out.append(v); return; }
        if (v instanceof Number n) { double d=n.doubleValue(); if (!Double.isFinite(d)) throw new M3ContractException("non-finite JSON number"); out.append(n); return; }
        if (v instanceof Map<?,?> m) {
            out.append('{'); boolean first=true;
            TreeMap<String,Object> entries=new TreeMap<>();
            m.forEach((k,x)->entries.put(k.toString(),x));
            if (entries.size()!=m.size()) throw new M3ContractException("duplicate JSON key");
            for (var e:entries.entrySet()) {
                if(!first) out.append(',');
                first=false;
                quote(e.getKey(),out);
                out.append(':');
                write(e.getValue(),out);
            }
            out.append('}'); return;
        }
        if (v instanceof Iterable<?> it) { out.append('['); boolean first=true; for(Object x:it){ if(!first)out.append(','); first=false; write(x,out);} out.append(']'); return; }
        throw new M3ContractException("unsupported canonical JSON type: "+v.getClass());
    }
    private static void quote(String s,StringBuilder out){
        out.append('"');
        for(int c:s.codePoints().toArray()){
            switch(c){
                case '"'->out.append("\\\"");
                case '\\'->out.append("\\\\");
                case '\b'->out.append("\\b");
                case '\f'->out.append("\\f");
                case '\n'->out.append("\\n");
                case '\r'->out.append("\\r");
                case '\t'->out.append("\\t");
                default->{
                    // UTF-8 cannot hold an unpaired surrogate; JSON.stringify escapes it as well.
                    if(c<0x20||c>=Character.MIN_SURROGATE&&c<=Character.MAX_SURROGATE)
                        out.append(String.format("\\u%04x",c));
                    else out.appendCodePoint(c);
                }
            }
        }
        out.append('"');
    }
    private static final class Parser {
        private final String s; private int i; private int depth;
        Parser(String s){this.s=Objects.requireNonNull(s);}
        boolean end(){return i>=s.length();}
        void ws(){while(!end()&&" \t\n\r".indexOf(s.charAt(i))>=0)i++;}
        Object value(){
            ws();
            if(end())throw new M3ContractException("unexpected JSON EOF");
            char c=s.charAt(i);
            if(c=='{'||c=='['){
                if(++depth>MAX_DEPTH)throw new M3ContractException("JSON nesting too deep");
                Object nested=c=='{'?object():array();
                depth--;
                return nested;
            }
            if(c=='"')return str();
            if(c=='t'){literal("true");return true;}
            if(c=='f'){literal("false");return false;}
            if(c=='n'){literal("null");return null;}
            return number();
        }
        Map<String,Object> object(){i++;TreeMap<String,Object> m=new TreeMap<>();ws();if(!end()&&s.charAt(i)=='}'){i++;return m;}while(true){ws();String k=str();ws();expect(':');Object v=value();if(m.containsKey(k))throw new M3ContractException("duplicate JSON key");m.put(k,v);ws();if(!end()&&s.charAt(i)=='}'){i++;return m;}expect(',');}}
        List<Object> array(){i++;List<Object>a=new ArrayList<>();ws();if(!end()&&s.charAt(i)==']'){i++;return a;}while(true){a.add(value());ws();if(!end()&&s.charAt(i)==']'){i++;return a;}expect(',');}}
        String str(){
            expect('"');
            StringBuilder o=new StringBuilder();
            while(!end()){
                char c=s.charAt(i++);
                if(c=='"')return o.toString();
                if(c<0x20)throw new M3ContractException("unescaped JSON control character");
                if(c!='\\'){o.append(c);continue;}
                if(end())throw new M3ContractException("bad JSON escape");
                char e=s.charAt(i++);
                switch(e){
                    case '"','\\','/'->o.append(e);
                    case 'b'->o.append('\b');
                    case 'f'->o.append('\f');
                    case 'n'->o.append('\n');
                    case 'r'->o.append('\r');
                    case 't'->o.append('\t');
                    case 'u'->o.append(hex());
                    default->throw new M3ContractException("bad JSON escape");
                }
            }
            throw new M3ContractException("unterminated JSON string");
        }
        char hex(){
            int end=i+4;
            if(end>s.length()||!s.substring(i,end).chars().allMatch(HexFormat::isHexDigit)){
                throw new M3ContractException("bad unicode escape");
            }
            char value=(char)HexFormat.fromHexDigits(s,i,end);
            i=end;
            return value;
        }
        Number number(){
            Matcher m=NUMBER.matcher(s).region(i,s.length());
            if(!m.lookingAt())throw new M3ContractException("bad JSON number");
            i=m.end();
            String n=m.group();
            if(n.chars().allMatch(c->c=='-'||c>='0'&&c<='9')){
                try{return Long.valueOf(n);}
                catch(NumberFormatException e){throw new M3ContractException("bad JSON number",e);}
            }
            double d=Double.parseDouble(n);
            if(!Double.isFinite(d))throw new M3ContractException("non-finite JSON number");
            return d;
        }
        void literal(String x){if(!s.startsWith(x,i))throw new M3ContractException("bad JSON literal");i+=x.length();}void expect(char c){ws();if(end()||s.charAt(i++)!=c)throw new M3ContractException("expected JSON token "+c);}
    }
}

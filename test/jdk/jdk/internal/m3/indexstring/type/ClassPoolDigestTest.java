/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Two classes of a pool whose names differ in an unpaired surrogate have two digests
 * @modules java.base/jdk.internal.m3.indexstring.type
 * @run main ClassPoolDigestTest
 */

import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import jdk.internal.m3.indexstring.type.MIndexClassKind;
import jdk.internal.m3.indexstring.type.MIndexClassMemberSpec;
import jdk.internal.m3.indexstring.type.MIndexClassPool;
import jdk.internal.m3.indexstring.type.MIndexClassSpec;

public final class ClassPoolDigestTest {
    private ClassPoolDigestTest() { }

    public static void main(String[] args) {
        List<String> texts = List.of("a?", "a\ud800", "a\udc00", "\ud83d\ude00", "\u00e9");
        Set<String> seen = new HashSet<>();
        for (String text : texts) {
            for (String digest : List.of(digest(text, "member"), digest("Name", text))) {
                if (!seen.add(digest)) {
                    throw new AssertionError("text " + texts.indexOf(text) + " has no own digest");
                }
            }
        }
        // The value before ill-formed text got its own ones.
        String digest = digest("\u00e9", "\ud83d\ude00");
        if (!digest.startsWith("3a8b183009b6c8f8f9278892")) throw new AssertionError(digest);
    }

    private static String digest(String name, String member) {
        MIndexClassPool pool = new MIndexClassPool(1);
        MIndexClassMemberSpec[] members = {MIndexClassMemberSpec.field(member, "I", 2)};
        return HexFormat.of().formatHex(pool.intern(new MIndexClassSpec(0, MIndexClassKind.CLASS,
                name, "p", "module", 1, 0, new int[0], members)).sha256());
    }
}

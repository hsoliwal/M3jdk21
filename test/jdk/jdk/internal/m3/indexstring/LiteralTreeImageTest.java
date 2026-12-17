/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary A search over a tree from an image ends, with matches inside the text, or it is refused
 * @modules java.base/jdk.internal.m3.indexstring
 * @run main/othervm LiteralTreeImageTest
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import jdk.internal.m3.indexstring.MIndexLiteralSearchTree;
import jdk.internal.m3.indexstring.MIndexLiteralSearchTree.Image;

public final class LiteralTreeImageTest {
    private static final String TEXT = "ushers and his heirs, she hid here";

    private LiteralTreeImageTest() { }

    public static void main(String[] args) throws InterruptedException {
        var builder = MIndexLiteralSearchTree.builder();
        String[] words = {"he", "she", "his", "hers", "ushers"};
        for (int i = 0; i < words.length; i++) builder.add(words[i], i);
        MIndexLiteralSearchTree tree = builder.freeze();
        Image image = tree.image();
        List<String> expected = matches(tree);
        List<String> copied = matches(MIndexLiteralSearchTree.fromImage(image));
        if (expected.size() != 10 || !expected.equals(copied)) {
            throw new AssertionError(expected + " and " + copied);
        }
        int refused = 0;
        int searched = 0;
        for (int state = 0; state < tree.stateCount(); state++) {
            for (int value = 0; value <= tree.stateCount(); value++) {
                int[] failure = image.failure();
                failure[state] = value;
                int[] lengths = image.outputLength();
                lengths[state] = value;
                if (search(image, failure, image.outputLength())) searched++; else refused++;
                if (search(image, image.failure(), lengths)) searched++; else refused++;
            }
        }
        if (refused == 0 || searched == 0) throw new AssertionError(refused + " " + searched);
    }

    /** Returns false if the image was refused. */
    private static boolean search(Image image, int[] failure, int[] lengths)
            throws InterruptedException {
        MIndexLiteralSearchTree tree;
        try {
            tree = MIndexLiteralSearchTree.fromImage(new Image(image.firstEdge(),
                    image.edgeCount(), image.terminalPayload(), failure, image.outputPayload(),
                    lengths, image.edgeChar(), image.edgeTarget()));
        } catch (IllegalArgumentException refused) {
            return false;
        }
        var result = new ArrayList<String>();
        var search = new Thread(() -> result.addAll(matches(tree)));
        search.setDaemon(true);
        search.start();
        search.join(60_000);
        String name = Arrays.toString(failure) + Arrays.toString(lengths);
        if (search.isAlive()) throw new AssertionError("no end of the search: " + name);
        if (result.isEmpty()) throw new AssertionError("no result: " + name);
        return true;
    }

    private static List<String> matches(MIndexLiteralSearchTree tree) {
        var found = new ArrayList<String>();
        tree.visitMatches(TEXT, (payload, start, end) -> found.add(payload + at(start, end)));
        var first = tree.findFirst(TEXT);
        found.add("first " + first.payload() + at(first.startUtf16(), first.endUtf16()));
        return found;
    }

    private static String at(int start, int end) {
        return " " + start + " " + TEXT.substring(start, end);
    }
}

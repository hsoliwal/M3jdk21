/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.List;

/**
 * What one aggregation groups by and accumulates.
 *
 * @param by          keyword fields of the group key (0 to 2); documents missing one are not counted
 * @param distinct    keyword field whose distinct values are counted per group, or empty
 * @param span        time bucket width in ms (timechart), 0 for none
 * @param timeField   numeric time field for buckets and transaction start/end
 * @param transaction accumulate start, end and ERROR/FATAL counts per group
 */
record GroupSpec(List<String> by, String distinct, long span, String timeField, boolean transaction) {

    GroupSpec {
        if (by.size() > 2) {
            throw new IllegalArgumentException("at most two group-by fields: " + by);
        }
        by.stream().filter(f -> !LogSchema.KEYWORDS.contains(f)).findFirst().ifPresent(f -> {
            throw new IllegalArgumentException("not a keyword field: " + f + " (groupable: " + LogSchema.KEYWORDS + ")");
        });
    }

    /** One keyword field, plain counts: per-segment ordinal arrays, no hashing. */
    boolean fast() {
        return by.size() == 1 && distinct.isEmpty() && span == 0 && !transaction;
    }
}

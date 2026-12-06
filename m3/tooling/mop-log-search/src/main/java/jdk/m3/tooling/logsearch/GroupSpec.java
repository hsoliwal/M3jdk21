/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.List;

/**
 * What one aggregation groups by and accumulates. Multi-valued keyword fields count a document once
 * per value (Splunk mvexpand semantics).
 *
 * @param by          keyword fields of the group key (0 to 2); documents missing one are not counted
 * @param distinct    keyword field whose distinct values are counted per group, or empty
 * @param span        time bucket width in ms (timechart), 0 for none
 * @param timeField   numeric time field for buckets and transaction start/end
 * @param transaction accumulate start, end and ERROR/FATAL counts per group
 * @param flag        keyword field whose presence is counted per group (density), or empty
 */
record GroupSpec(List<String> by, String distinct, long span, String timeField, boolean transaction, String flag) {

    GroupSpec(List<String> by, String distinct, long span, String timeField, boolean transaction) {
        this(by, distinct, span, timeField, transaction, "");
    }

    /** Rejects more than two group fields or fields that are not groupable keywords of the index. */
    GroupSpec validate(List<String> keywords) {
        if (by.size() > 2) {
            throw new IllegalArgumentException("at most two group-by fields: " + by);
        }
        by.stream().filter(f -> !keywords.contains(f)).findFirst().ifPresent(f -> {
            throw new IllegalArgumentException("not a keyword field: " + f + " (groupable: " + keywords + ")");
        });
        return this;
    }

    /** One keyword field, plain counts: per-segment ordinal arrays, no hashing. */
    boolean fast() {
        return by.size() == 1 && distinct.isEmpty() && span == 0 && !transaction && flag.isEmpty();
    }
}

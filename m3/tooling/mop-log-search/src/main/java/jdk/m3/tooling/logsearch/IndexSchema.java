/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.List;
import java.util.Map;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.queryparser.flexible.standard.config.PointsConfig;
import org.apache.lucene.search.Sort;

/**
 * What the {@link SearchEngine} needs to know about one index: query analysis, numeric fields, groupable
 * keyword fields (sorted or sorted-set doc values), the default full-text field, and how plain hits
 * are ordered and shown.
 *
 * @param name         index name (log, code)
 * @param analyzer     per-field query analyzer
 * @param points       numeric fields for range queries
 * @param keywords     groupable keyword fields
 * @param defaultField field of unqualified terms
 * @param hitOrder     deterministic order of listed hits
 * @param hitFields    stored fields shown per hit
 */
record IndexSchema(String name, Analyzer analyzer, Map<String, PointsConfig> points, List<String> keywords,
                   String defaultField, Sort hitOrder, List<String> hitFields) {
}

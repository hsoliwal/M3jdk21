<!-- SPDX-License-Identifier: Apache-2.0 -->
# MOP catalogue receipts, 2026-12-06

These are data-only receipts from the 2026-12-06 MOP verifier run on M3JDK21 master
`7a347bb8ccd69e4387bebe50e3c088dac0cf7de6` (`src/`). They were copied from the verifier slots. The
`m3/tooling/mop-cpu-tools` suite regenerates the census and the candidate evaluation exactly (see that project's
README). The data files are licensed under Apache-2.0, like this README. TSV files cannot carry an SPDX line, so this
README states the license for them. No source body is included. Paths and method symbols name atoms of the public
M3JDK21 tree.

| File | Slot source (sha256 of the slot file) | Content |
|---|---|---|
| `CANDIDATE_EVALUATION.tsv` | `census/run2/CANDIDATE_EVALUATION.tsv` (`1f03ab99…`, CRLF) | Exhaustive differential of each idiom against its canonical JDK candidate: domain, inputs, divergences (capped at `>=1000000`), first divergent inputs. Stored with LF line ends (`cf17f9ae…`), byte-identical to `CandidateEvaluation` output |
| `CENSUS_BY_OWNER.tsv` | `census/run2/CENSUS_BY_OWNER.tsv` (`033a243e…`) | Per rule (no header): `id`, `M3`, `UPSTREAM`, `VENDORED` covered-line counts of the 20-rule regex census. Equal to the `PatternCensus` body |
| `CEIL_POW2_RECURRENCE.tsv` | `CEIL_POW2_RECURRENCE.tsv` (`0a7b88b3…`) | The ceiling-power-of-two loop atom at 8 M3-owned and 2 upstream sites: form, guard, recipe eligibility |
| `TYPE_SPECIALIZATION_FAMILIES.tsv` | `mop1/TYPE_SPECIALIZATION_FAMILIES.tsv` (`0f46ac8f…`) | LOGIC-plane method clusters of 3 or more first-party collection atoms whose classes differ only by primitive-type words. Columns (no header): `redundant_tokens = (members-1)*tokens`, `members`, `tokens`, `family`, `representative_atom` |
| `TYPE_SPECIALIZATION_FAMILIES_SUMMARY.tsv` | derived from the row above | Per family: method clusters, clustered methods, redundant tokens (97 clusters, 521 methods, 16,648 redundant tokens in 34 families) |

The summary was derived with
`awk -F'\t' '{c[$4]++; m[$4]+=$2; r[$4]+=$1} END{for(f in c) printf "%s\t%d\t%d\t%d\n", f, c[f], m[f], r[f]}'`,
sorted by redundant tokens (descending), then family.

Limits: The census counts covered lines of regex matches. It does not count semantic instances. A divergence count
describes the idiom only. It does not judge any call site, because a site's own guards can exclude the divergent
inputs. The type-specialization families come from the Maven CodeClustering LOGIC plane. They are template
candidates, not proofs of equivalence.

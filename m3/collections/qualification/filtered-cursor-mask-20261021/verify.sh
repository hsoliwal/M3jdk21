#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors.
set -euo pipefail
export LC_ALL=C
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../../.." && pwd)"
manifest="$root/m3/collections/qualification/current-wrapper-arraymask-convergence/SOURCE_MANIFEST.tsv"
[[ -f "$manifest" ]] || { echo "FAIL absent receiving manifest"; exit 11; }
# Explicit successor checks current owners without reinterpreting the historical receipt.
if [[ "${1:-}" == --current-source-20261203 || "${1:-}" == --current-source-20261212 ]]; then
    [[ "$#" -eq 1 ]] || { echo "FAIL unexpected successor arguments"; exit 10; }
    [[ "$(sha256sum "$manifest" | cut -d' ' -f1)" == 97cce5052db4c500baaabd554a786908f26dd6a3b3e08799cd60cc1d9eb30dd9 ]] || {
        echo "FAIL historical manifest drift"; exit 18;
    }
    count=0
    # Only these two existing owners have advanced since the previous receipt.
    declare -A successor_sha successor_blob
    if [[ "$1" == --current-source-20261212 ]]; then
        while read -r sha git_id owner; do
            successor_sha[$owner]=$sha
            successor_blob[$owner]=$git_id
        done <<'CHANGED_20261212'
d133235b8a8abcb503b54086cb3f67fa3aa2ad922719de1f0a0087971302d51d b4320ea7fe4e98e5b83e07535918fe5a6b9dc49e src/java.base/share/classes/java/util/CollectionViews.java
d3ab59384f24ae88907365fc85c45ea116e17fd60d2f542772ca97ca848c8bf8 89166b96b2c08ba01ab3003a86eba3fcfced9204 src/jdk.m3.collections/share/classes/jdk/internal/m3/collections/FilteredLists.java
CHANGED_20261212
    fi
    while read -r after blob path; do
        if [[ -n "${successor_sha[$path]:-}" ]]; then
            after=${successor_sha[$path]}
            blob=${successor_blob[$path]}
        fi
        [[ -f "$root/$path" ]] || { echo "FAIL absent successor owner $path"; exit 14; }
        [[ "$(sha256sum "$root/$path" | cut -d' ' -f1)" == "$after" ]] || {
            echo "FAIL SHA-256 successor drift $path"; exit 15;
        }
        [[ "$(git -C "$root" hash-object "$path")" == "$blob" ]] || {
            echo "FAIL Git blob successor drift $path"; exit 16;
        }
        count=$((count+1))
    done <<'CURRENT_SOURCE_20261203'
d75055af03306a4a2926df15995edcc292cb853c4613dd327a3bbf71cb821f81 4a1fcb4ea517ad7dbb78631e819077dc97993833 src/java.base/share/classes/java/util/CollectionViews.java
9328fb80c547354b1325eaee76175728a461e16a905026306169e52fbede380e f158f8f28b06310a0e9ff6a07507ce96a41ad192 src/jdk.m3.collections/share/classes/jdk/internal/m3/collections/FilteredLists.java
0aacceb331990465f2e0a60b8f19582c08ad3d183a8e704303ec8d7a4315a949 56c5f94fb6aa5c2f90c2d42bf4c3b6738a21078f src/jdk.m3.collections/share/classes/jdk/m3/collections/FilteredDeques.java
f825f6a4c4228f12c03990123cd468d6189e5662dd70d8ca38f68a2c62c1771f 67bc838c29ec98d0f4d3d0d66c20af4bb3998d55 src/jdk.m3.collections/share/classes/jdk/m3/collections/FilteredViews.java
2a89e7cf879444b101b0f7886bb7ee5820f90e9bd850b0f42b1317d4c54844f5 55832ee8709f7e20f1fef451f08121f9dc39b31c test/jdk/java/util/CollectionViews/M3CollectionViewsCursorMaskContract.java
3be78d434493c6c9c59623733508816f098fdf504441e5b502cfeed8ae4403f8 6f57ff606e48be8be6a68fec34fd01f979654b7e test/jdk/jdk/m3/collections/FilteredCursorStateNativeProof.java
b67c0f3d495cb546b646c511c3ed22db9c306645a9001b0f738e03dfe1fddccf 7cf038d2494924da693c4e192ab0de962589a5d8 test/jdk/jdk/m3/collections/FilteredCursorStateProof.java
3ba021662133982619ad7c7b709d7a8a877b8c05a4c3e84f46362e0a0d6a4372 1bec856822c9278708d7c5a25c3fda771e4400ea test/jdk/jdk/m3/collections/FilteredCursorStateTest.java
CURRENT_SOURCE_20261203
    [[ "$count" -eq 8 ]] || { echo "FAIL expected 8 successor owners"; exit 17; }
    echo "PASS: eight exact ${1#--} owners; historical receipt preserved"
    echo "NOTE: source identity is not JVM compilation, JNI, jtreg or SDK_EXECUTION evidence"
    exit 0
fi
count=0
existing=0
previous=''
while IFS=$'\t' read -r path before after blob resource || [[ -n "${path:-}" ]]; do
    [[ -z "${path:-}" || "${path:0:1}" == '#' ]] && continue
    [[ "$path" > "$previous" && -n "$resource" ]] || {
        echo "FAIL unsorted or incomplete receiving record $path"; exit 12;
    }
    [[ "$path" != /* && "$path" != *'..'* && "$resource" != */* ]] || {
        echo "FAIL unsafe receiving path"; exit 13;
    }
    [[ -f "$root/$path" ]] || { echo "FAIL absent product owner $path"; exit 14; }
    [[ "$(sha256sum "$root/$path" | cut -d' ' -f1)" == "$after" ]] || {
        echo "FAIL SHA-256 product drift $path"; exit 15;
    }
    [[ "$(git -C "$root" hash-object "$path")" == "$blob" ]] || {
        echo "FAIL Git blob drift $path"; exit 16;
    }
    [[ "$before" == ABSENT ]] || existing=$((existing+1))
    previous="$path"
    count=$((count+1))
done < "$manifest"
[[ "$count" -eq 8 && "$existing" -eq 4 ]] || {
    echo "FAIL expected 8 postimages and 4 modified current owners"; exit 17;
}
echo "PASS: eight exact current M3JDK21 Java/JNI-preserving cursor source postimages"
echo "NOTE: source identity is not JVM compilation, JNI, jtreg or SDK_EXECUTION evidence"

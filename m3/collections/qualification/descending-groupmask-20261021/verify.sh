#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Copyright 2026 Hitesh Soliwal and contributors.
set -euo pipefail
export LC_ALL=C
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../../.." && pwd)"
manifest="$repo_root/m3/collections/qualification/descending-groupmask-20261021/SOURCE_MANIFEST.tsv"
if [[ "$#" -eq 1 && "$1" == --current-source-20261212 ]]; then
  [[ "$(sha256sum "$manifest" | cut -d' ' -f1)" == 4d11d89a94593e49724822422792e8c729b5fcdc478959a6d40b216be058377b ]] || exit 15
  manifest="$repo_root/m3/collections/qualification/descending-groupmask-20261021/SOURCE_MANIFEST_20261212.tsv"
  [[ "$(sha256sum "$manifest" | cut -d' ' -f1)" == f7bb4d69131180eaca486384681dde31c1a735466ea7faeca8c7198f3786cb3c ]] || exit 16
elif [[ "$#" -ne 0 ]]; then
  echo "FAIL: unknown manifest option" >&2
  exit 17
fi
previous=
count=0
while IFS=$'\t' read -r path before after git_blob; do
  [[ -z "${path:-}" || "${path:0:1}" == '#' ]] && continue
  [[ "$path" > "$previous" && "$path" != /* && "$path" != *'..'* ]] || {
    echo "FAIL: unsafe or out-of-order product source $path" >&2; exit 10;
  }
  [[ -f "$repo_root/$path" ]] || { echo "FAIL: absent product source $path" >&2; exit 11; }
  [[ "$(sha256sum "$repo_root/$path" | cut -d' ' -f1)" == "$after" ]] || {
    echo "FAIL: product SHA-256 drift $path" >&2; exit 12;
  }
  [[ "$(git -C "$repo_root" hash-object "$path")" == "$git_blob" ]] || {
    echo "FAIL: product Git blob drift $path" >&2; exit 13;
  }
  previous="$path"
  count=$((count+1))
done < "$manifest"
[[ "$count" -eq 3 ]] || { echo "FAIL: expected three product sources" >&2; exit 14; }
echo "PASS: three source-sealed M3JDK21 indexed descending group-mask files"
echo "NOTE: no product build or JNI success implied by source hash verification"

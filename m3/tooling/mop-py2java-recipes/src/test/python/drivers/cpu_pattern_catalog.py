# SPDX-License-Identifier: Apache-2.0
"""Parity stand-in (lane T2) for the owner's cpu_pattern_catalog, which the tools-cpullm snapshot lacks:
catalog(roots) returns the record the driver installed (lane P2's oracle used the same shim). Lives in the
driver folder, which precedes tools-cpullm on sys.path, so the oracle and the transpiler both see it."""
_CATALOG = [None]


def set_catalog(record):
    _CATALOG[0] = record


def catalog(roots):
    return _CATALOG[0]

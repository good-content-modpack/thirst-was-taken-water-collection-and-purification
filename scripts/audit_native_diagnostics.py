#!/usr/bin/env python3
"""Narrow owning-gate check: required count and actual latest/DEBUG failed operations."""
from pathlib import Path
import re
import sys

FAILURES = ('/ERROR]', '/FATAL]', '[ERROR]', '[FATAL]', 'Mixin apply failed',
            'Could not decode GlobalLootModifier')


GAME_TEST_HEADER = r'^\[[^\]\r\n]+\] \[[^\]\r\n]+/INFO\] \[net\.minecraft\.gametest\.framework\.GameTestServer/\]: '
COMPLETE = re.compile(GAME_TEST_HEADER + r'=+ (\d+) GAME TESTS COMPLETE =+$', re.MULTILINE)
PASSED = re.compile(GAME_TEST_HEADER + r'All (\d+) required tests passed :\)$', re.MULTILINE)
DEBUG_HEADER = re.compile(r'^\[[^\]\r\n]+\] \[[^\]\r\n]+/DEBUG\] \[[^\]\r\n]+\]: ', re.MULTILINE)


def check_native_texts(latest, debug, required):
    if COMPLETE.findall(latest) != [str(required)] or PASSED.findall(latest) != [str(required)]:
        raise AssertionError('Missing exact required native completion')
    failures = [(name, number, line) for name, text in [('latest', latest), ('debug', debug)]
                for number, line in enumerate(text.splitlines(), 1)
                if any(cause in line for cause in FAILURES)]
    if failures:
        raise AssertionError(f'Native failed operations (original logs retained): {failures[:8]}')
    if not DEBUG_HEADER.search(debug):
        raise AssertionError('Missing actual native DEBUG-level evidence')


if __name__ == '__main__':
    required, latest, debug = sys.argv[1:]
    check_native_texts(Path(latest).read_text(), Path(debug).read_text(), int(required))

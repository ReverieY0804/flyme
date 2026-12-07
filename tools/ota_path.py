# -*- coding: utf-8 -*-
"""Locate the Flyme OTA zip without hard-coding an author-specific path.

Resolution order:
    1. explicit path given on the command line (first positional argument)
    2. the ``FLYME_OTA`` environment variable
    3. ``update.zip`` in the current working directory
    4. fail with a helpful message

Historically these scripts defaulted to ``R:\\update.zip``, which only existed
on the author's machine.  That turned a missing-argument mistake into a
confusing ``FileNotFoundError`` deep inside ``zipfile``, so the default is now
explicit about what it wants.
"""

import os
import sys

ENV_VAR = 'FLYME_OTA'


def resolve_ota_path(args):
    """Return a path to the OTA zip, or exit with a usage message."""
    args = list(args)

    # Skip flags such as --json / --build so they are not mistaken for the path.
    positional = [a for a in args if not a.startswith('-')]
    if positional:
        path = positional[0]
        if not os.path.isfile(path):
            sys.exit('error: OTA zip not found: %s' % path)
        return path

    env = os.environ.get(ENV_VAR)
    if env:
        if not os.path.isfile(env):
            sys.exit('error: %s points to a missing file: %s' % (ENV_VAR, env))
        return env

    cwd = os.path.join(os.getcwd(), 'update.zip')
    if os.path.isfile(cwd):
        return cwd

    sys.exit(
        'error: no OTA zip given.\n'
        '\n'
        '  usage: python %s <path-to-update.zip>\n'
        '\n'
        '  or set the FLYME_OTA environment variable, e.g.\n'
        '    Windows  set FLYME_OTA=D:\\ota\\update.zip\n'
        '    Linux    export FLYME_OTA=/data/ota/update.zip\n'
        '\n'
        '  (a file named update.zip in the current directory also works)'
        % os.path.basename(sys.argv[0] or 'script.py')
    )
# Super Wallpapers for Samsung - brings Xiaomi's and Meizu's super wallpapers to Samsung Galaxy phones
# Copyright (C) 2026 Hüseyin Yamakoğlu <huseyin@yamakoglu.com>
#
# This file is part of Super Wallpapers for Samsung.
#
# Super Wallpapers for Samsung is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, version 3.
#
# Super Wallpapers for Samsung is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with Super Wallpapers for Samsung.  If not, see <https://www.gnu.org/licenses/>.
#
# SPDX-License-Identifier: GPL-3.0-only

"""Checks on a connected phone that a changed brightness keeps the colours. Computers have no such graphics chip.

Nothing is installed: the phone runs two files from its temporary folder, which are deleted afterwards.
Usage: ./gradlew :app:buildShim, then python tools/check_brightness.py [serial number]. Needs JAVA_HOME and ANDROID_HOME.
"""

import os
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).parent.parent
SDK = Path(os.environ['ANDROID_HOME'])
JAVA = Path(os.environ['JAVA_HOME']) / 'bin'
ADB = [str(SDK / 'platform-tools/adb') if (SDK / 'platform-tools').exists() else 'adb'] + (['-s', sys.argv[1]] if len(sys.argv) > 1 else [])
PHONE = '/data/local/tmp/'


def newest(pattern):
    return str(max(SDK.glob(pattern), key=lambda path: path.stat().st_mtime))


def run(*command):
    return subprocess.run([str(part) for part in command], check=True, capture_output=True, text=True).stdout


with tempfile.TemporaryDirectory() as folder:
    android = newest('platforms/*/android.jar')
    run(JAVA / 'javac', '--release', '11', '-nowarn', '-cp', android, '-d', folder, ROOT / 'tools/BrightnessCheck.java')
    check = Path(folder) / 'check.jar'
    run(JAVA / 'java', '-cp', newest('build-tools/*/lib/d8.jar'), 'com.android.tools.r8.D8', '--min-api', '30', '--lib', android,
        '--output', check, *Path(folder).glob('*.class'))
    run(*ADB, 'push', check, PHONE + 'check.jar')
    run(*ADB, 'push', ROOT / 'app/build/generated/assets/buildShim/shim.dex', PHONE + 'shim.dex')
    answer = run(*ADB, 'shell', f'cd {PHONE}; CLASSPATH=shim.dex:check.jar app_process / BrightnessCheck 2>&1; rm shim.dex check.jar')
print(answer)
sys.exit('ALL GOOD' not in answer)

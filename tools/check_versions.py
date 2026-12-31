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

"""Tells which libraries and tools of the build are not the newest stable ones, and fails when there are any.

Usage: python tools/check_versions.py
"""

import re
import sys
import tomllib
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).parent.parent
MAVEN = "https://dl.google.com/dl/android/maven2", "https://repo.maven.apache.org/maven2"


def fetch(url):
    with urllib.request.urlopen(url, timeout=30) as answer:
        return answer.read().decode()


def newest(versions):
    """Stable versions are only numbers: no "-alpha01", no "-RC2"."""
    stable = [v for v in versions if re.fullmatch(r"\d+(\.\d+)*", v)]
    return max(stable, key=lambda v: [int(n) for n in v.split(".")])


def newest_library(module):
    group, name = module.split(":")
    for repository in MAVEN:
        try:
            metadata = fetch(f"{repository}/{group.replace('.', '/')}/{name}/maven-metadata.xml")
        except urllib.error.HTTPError as error:
            if error.code != 404:
                raise
        else:
            return newest(v.text for v in ET.fromstring(metadata).iter("version"))
    raise LookupError(module)


def in_file(path, pattern):
    return ".".join(re.search(pattern, (ROOT / path).read_text(encoding="utf-8")).groups())


def check():
    """Yields a name, the version in use and the newest one."""
    catalog = tomllib.loads((ROOT / "gradle/libs.versions.toml").read_text(encoding="utf-8"))
    modules = {library["module"]: library for library in catalog["libraries"].values()}
    modules |= {f"{plugin['id']}:{plugin['id']}.gradle.plugin": plugin for plugin in catalog["plugins"].values()}
    used = {name: catalog["versions"][entry["version"]["ref"]] for name, entry in modules.items() if "version" in entry}
    with ThreadPoolExecutor() as pool:  # those without a version follow the Compose BOM
        yield from zip(used, used.values(), pool.map(newest_library, used))

    gradle = in_file("gradle/wrapper/gradle-wrapper.properties", r"gradle-([\d.]+)-bin")
    yield "Gradle", gradle, re.search(r'"version" : "([^"]+)"', fetch("https://services.gradle.org/versions/current"))[1]

    workflows = "".join(file.read_text(encoding="utf-8") for file in (ROOT / ".github/workflows").iterdir())
    for action, version in sorted(set(re.findall(r"uses: (\S+)@\S+(?: # v(\S+))?", workflows))):
        with urllib.request.urlopen(f"https://github.com/{action}/releases/latest", timeout=30) as answer:
            yield action, version, re.search(r"/v([^/]+)$", answer.url)[1]  # GitHub leads to the page of the newest one

    sdk = ET.fromstring(fetch("https://dl.google.com/android/repository/repository2-3.xml"))
    stable = next(channel.get("id") for channel in sdk.iter("channel") if channel.text == "stable")
    packages = [p.get("path") for p in sdk.iter("remotePackage") if p.find("channelRef").get("ref") == stable]
    for name, prefix, version in (
        ("NDK", "ndk;", in_file("app/build.gradle.kts", r'ndkVersion = "([^"]+)"')),
        ("compileSdk", "platforms;android-", in_file("app/build.gradle.kts", r"release\((\d+)\) \{ minorApiLevel = (\d+) }")),
    ):
        yield name, version, newest(p.removeprefix(prefix) for p in packages if p.startswith(prefix))


old = 0
for name, used, latest in check():
    print(f"{name} {used}" + ("" if used == latest else f" -> {latest}"))
    old += used != latest
sys.exit(f"{old} not up to date" if old else None)

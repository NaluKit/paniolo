#!/usr/bin/env bash
#
# Copyright © 2026 Frank Hossfeld
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#
# SPDX-License-Identifier: Apache-2.0
#

# Tests sbom-inventory.py with a small JAR, SBOM and catalog: a consistent JAR is completed (and
# stays the same when run again); a changed resource hash, a removed embedded component, a removed
# resource, an unrecorded resource and an unrecorded embedded component each fail.
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
failed=0

# fixture <dir> [omit-embedded] [omit-font] [extra-font] [extra-embedded] [wrong-hash]
fixture() {
  python3 - "$@" <<'PY'
import hashlib, json, sys, zipfile
from pathlib import Path
d = Path(sys.argv[1]); d.mkdir(parents=True)
opts = set(sys.argv[2:])
font = b"font-bytes"
sha = hashlib.sha256(font).hexdigest()
with zipfile.ZipFile(d / "app.jar", "w") as z:
    if "omit-font" not in opts:
        z.writestr("fonts/Plex.ttf", font)
    if "extra-font" in opts:
        z.writestr("fonts/Other.ttf", b"other")
    if "omit-embedded" not in opts:
        z.writestr("META-INF/maven/org.example/inner/pom.properties",
                   "groupId=org.example\nartifactId=inner\nversion=1.0\n")
    if "extra-embedded" in opts:
        z.writestr("META-INF/maven/org.example/stray/pom.properties",
                   "groupId=org.example\nartifactId=stray\nversion=2.0\n")
    z.writestr("META-INF/maven/org.example/outer/pom.properties",
               "groupId=org.example\nartifactId=outer\nversion=1.0\n")
(d / "bom.json").write_text(json.dumps({
    "metadata": {"component": {"type": "library", "name": "app", "version": "1", "bom-ref": "app"}},
    "components": [{"type": "library", "group": "org.example", "name": "outer", "version": "1.0",
                    "bom-ref": "pkg:maven/org.example/outer@1.0?type=jar",
                    "purl": "pkg:maven/org.example/outer@1.0?type=jar"}]}))
(d / "catalog.json").write_text(json.dumps({
    "embeddedMaven": [{"coordinate": "org.example:inner:1.0", "container": "org.example:outer",
                       "carriers": ["app"], "licenses": [{"id": "CDDL-1.1", "scope": "all"}],
                       "sourceUrl": "https://example.org/inner-sources.jar", "noticeFile": "NOTICE"}],
    "resources": [{"path": "fonts/Plex.ttf", "name": "Plex", "version": "3.006",
                   "sha256": "0" * 64 if "wrong-hash" in opts else sha, "carriers": ["app"],
                   "origin": "https://example.org/plex", "copyright": "(c) example",
                   "noticeFile": "NOTICE", "unmodified": True,
                   "licenses": [{"id": "OFL-1.1", "scope": "the font"}]}]}))
PY
}

run() { python3 "$HERE/sbom-inventory.py" "$1/bom.json" "$1/app.jar" app "$1/catalog.json"; }

expect_fail() {
  local name=$1; shift
  fixture "$WORK/$name" "$@"
  if run "$WORK/$name" > "$WORK/out.txt" 2>&1; then
    echo "FAIL: $name should have failed" >&2; failed=1
  fi
}

fixture "$WORK/ok"
if ! run "$WORK/ok" > "$WORK/out.txt" 2>&1; then
  echo "FAIL: consistent JAR was rejected" >&2; cat "$WORK/out.txt" >&2; failed=1
else
  python3 - "$WORK/ok/bom.json" <<'PY' || failed=1
import json, sys
b = json.load(open(sys.argv[1]))
res = b["metadata"]["component"]["components"][0]
assert res["type"] == "file" and res["hashes"][0]["alg"] == "SHA-256", res
assert res["licenses"][0]["license"]["id"] == "OFL-1.1", res
inner = b["components"][0]["components"][0]
assert inner["purl"] == "pkg:maven/org.example/inner@1.0?type=jar", inner
assert {"name": "paniolo:bundled", "value": "true"} in inner["properties"], inner
print("completed SBOM as expected")
PY
  cp "$WORK/ok/bom.json" "$WORK/first.json"
  run "$WORK/ok" > /dev/null
  cmp -s "$WORK/first.json" "$WORK/ok/bom.json" || { echo "FAIL: second run changed the SBOM" >&2; failed=1; }
fi

expect_fail changed-hash wrong-hash
expect_fail removed-embedded omit-embedded
expect_fail removed-resource omit-font
expect_fail unrecorded-resource extra-font
expect_fail unrecorded-embedded extra-embedded

exit $failed

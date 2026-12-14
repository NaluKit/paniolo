#!/usr/bin/env python3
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

"""Completes the CycloneDX SBOM of a module with what the Maven dependencies do not describe.

The SBOM plugin lists Maven dependencies only. A release JAR also bundles

* Maven components that sit inside another dependency (the JAXB classes in jaxb-core and
  jaxb-impl): they are added as nested components of the dependency that contains them, and
* resources such as fonts and rule archives: they are added as file components of the artifact
  (metadata.component) with their SHA-256, version, origin and license.

Both come from scripts/release/sbom-inventory.json and are checked against the packaged JAR:
a font or archive that is not in the catalog, a changed SHA-256, a catalog entry that the JAR
does not contain and an embedded component that is not recorded all fail. Only what is found
in the JAR is marked as bundled.

Usage: sbom-inventory.py <bom.json> <jar or JAR path without .jar> <artifactId> [<catalog>]
"""

import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

RESOURCE = re.compile(r"\.(ttf|otf|woff2?|zip)$", re.IGNORECASE)
POM_PROPERTIES = re.compile(r"^META-INF/maven/([^/]+)/([^/]+)/pom\.properties$")
MARK = "paniolo:inventory"


def prop(name, value):
    return {"name": name, "value": value}


def licenses_of(entries):
    licenses, properties = [], []
    for entry in entries:
        license_ = {"acknowledgement": "declared"}
        if "id" in entry:
            license_["id"] = entry["id"]
            key = entry["id"]
        else:
            license_["name"] = entry["name"]
            key = entry["name"]
        licenses.append({"license": license_})
        properties.append(prop("paniolo:license-scope:" + key, entry["scope"]))
    return licenses, properties


def pom_properties(zf, name):
    values = {}
    for line in zf.read(name).decode("utf-8", "replace").splitlines():
        if "=" in line and not line.startswith("#"):
            key, _, value = line.partition("=")
            values[key.strip()] = value.strip()
    return values


def strip_inventory(bom):
    """Removes what an earlier run added, so that the tool can run again on the same file."""

    def keep(component):
        return not any(p.get("name") == MARK for p in component.get("properties", []))

    def clean(components):
        kept = [c for c in components if keep(c)]
        for c in kept:
            if "components" in c:
                c["components"] = clean(c["components"])
                if not c["components"]:
                    del c["components"]
        return kept

    main = bom["metadata"]["component"]
    if "components" in main:
        main["components"] = clean(main["components"])
        if not main["components"]:
            del main["components"]
    bom["components"] = clean(bom.get("components", []))


def known_coordinates(bom):
    known = set()

    def walk(component):
        known.add((component.get("group", ""), component["name"], component.get("version", "")))
        for child in component.get("components", []):
            walk(child)

    walk(bom["metadata"]["component"])
    for component in bom.get("components", []):
        walk(component)
    return known


def inventory(bom, zf, jar_name, artifact, catalog):
    errors = []
    strip_inventory(bom)
    main = bom["metadata"]["component"]
    known = known_coordinates(bom)
    names = zf.namelist()

    # --- embedded Maven components -------------------------------------------------------
    recorded = {e["coordinate"]: e for e in catalog["embeddedMaven"]}
    found = set()
    for name in names:
        match = POM_PROPERTIES.match(name)
        if not match:
            continue
        values = pom_properties(zf, name)
        group = values.get("groupId", match.group(1))
        artifact_id = values.get("artifactId", match.group(2))
        version = values.get("version", "")
        if (group, artifact_id, version) in known:
            continue
        coordinate = "%s:%s:%s" % (group, artifact_id, version)
        entry = recorded.get(coordinate)
        if entry is None:
            errors.append("embedded component %s is in %s but neither in the SBOM nor in the "
                          "catalog" % (coordinate, jar_name))
            continue
        found.add(coordinate)
        container = next((c for c in bom.get("components", [])
                          if "%s:%s" % (c.get("group", ""), c["name"]) == entry["container"]), None)
        if container is None:
            errors.append("%s should be nested in %s, which the SBOM does not list"
                          % (coordinate, entry["container"]))
            continue
        purl = "pkg:maven/%s/%s@%s?type=jar" % (group, artifact_id, version)
        licenses, scopes = licenses_of(entry["licenses"])
        container.setdefault("components", []).append({
            "type": "library",
            "bom-ref": purl,
            "group": group,
            "name": artifact_id,
            "version": version,
            "scope": "required",
            "licenses": licenses,
            "purl": purl,
            "externalReferences": [{"type": "distribution", "url": entry["sourceUrl"],
                                    "comment": "sources of the bundled version"}],
            "properties": [prop(MARK, "embedded-maven"),
                           prop("paniolo:bundled", "true"),
                           prop("paniolo:bundled-in", jar_name),
                           prop("paniolo:contained-in", container["purl"]),
                           prop("paniolo:notice", entry["noticeFile"])] + scopes,
        })
    for coordinate, entry in recorded.items():
        if artifact in entry["carriers"] and coordinate not in found:
            errors.append("catalog lists the embedded component %s for %s, but %s does not "
                          "contain it" % (coordinate, artifact, jar_name))

    # --- resources -----------------------------------------------------------------------
    resources = {r["path"]: r for r in catalog["resources"]}
    ignored = {i["path"] for i in catalog.get("ignoredResources", [])}
    present = set()
    for name in names:
        if not RESOURCE.search(name) or name in ignored:
            continue
        entry = resources.get(name)
        if entry is None:
            errors.append("resource %s is in %s but not in the catalog" % (name, jar_name))
            continue
        present.add(name)
        sha256 = hashlib.sha256(zf.read(name)).hexdigest()
        if sha256 != entry["sha256"]:
            errors.append("resource %s: SHA-256 in %s is %s, the catalog says %s"
                          % (name, jar_name, sha256, entry["sha256"]))
            continue
        licenses, scopes = licenses_of(entry["licenses"])
        properties = [prop(MARK, "resource"),
                      prop("paniolo:bundled", "true"),
                      prop("paniolo:bundled-in", jar_name),
                      prop("paniolo:path", name),
                      prop("paniolo:origin", entry["origin"]),
                      prop("paniolo:unmodified", "true" if entry["unmodified"] else "false"),
                      prop("paniolo:notice", entry["noticeFile"])]
        if "modification" in entry:
            properties.append(prop("paniolo:modification", entry["modification"]))
        if "licenseFile" in entry:
            properties.append(prop("paniolo:license-file", entry["licenseFile"]))
        if "licenseFileInArchive" in entry:
            properties.append(prop("paniolo:license-file-in-archive", entry["licenseFileInArchive"]))
        component = {
            "type": "file",
            "bom-ref": "paniolo-resource:" + name,
            "name": name.rsplit("/", 1)[-1],
            "version": entry["version"],
            "description": entry["name"],
            "scope": "required",
            "copyright": entry["copyright"],
            "hashes": [{"alg": "SHA-256", "content": sha256}],
            "licenses": licenses,
            "properties": properties + scopes,
        }
        if entry["origin"].startswith("https://"):
            component["externalReferences"] = [{"type": "website", "url": entry["origin"].split(" ")[0]}]
        main.setdefault("components", []).append(component)
    for path, entry in resources.items():
        if artifact in entry["carriers"] and path not in present:
            errors.append("catalog lists the resource %s for %s, but %s does not contain it"
                          % (path, artifact, jar_name))

    for container in bom.get("components", []):
        if "components" in container:
            container["components"].sort(key=lambda c: c["bom-ref"])
    if "components" in main:
        main["components"].sort(key=lambda c: c["bom-ref"])
    return errors


def jar_of(argument):
    """The JAR the SBOM describes: <base>-all.jar (shaded) if it exists, else <base>.jar, else
    the argument itself if it is a file. None for a module without a JAR (the parent POM)."""
    for candidate in (argument + "-all.jar", argument + ".jar", argument):
        if Path(candidate).is_file():
            return Path(candidate)
    return None


def main(argv):
    if len(argv) not in (4, 5):
        print(__doc__, file=sys.stderr)
        return 2
    bom_path, artifact = Path(argv[1]), argv[3]
    jar_path = jar_of(argv[2])
    if jar_path is None:
        print("SBOM inventory: %s has no JAR, nothing to complete" % artifact)
        return 0
    catalog_path = Path(argv[4]) if len(argv) == 5 else Path(__file__).with_name("sbom-inventory.json")
    bom = json.loads(bom_path.read_text(encoding="utf-8"))
    catalog = json.loads(catalog_path.read_text(encoding="utf-8"))
    with zipfile.ZipFile(jar_path) as zf:
        errors = inventory(bom, zf, jar_path.name, artifact, catalog)
    if errors:
        for error in errors:
            print("SBOM inventory: " + error, file=sys.stderr)
        return 1
    bom_path.write_text(json.dumps(bom, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    added = sum(1 for _ in _inventory_components(bom))
    print("SBOM inventory: %s completed with %d bundled components and resources (%s)"
          % (bom_path.name, added, jar_path.name))
    return 0


def _inventory_components(bom):
    def walk(component):
        if any(p.get("name") == MARK for p in component.get("properties", [])):
            yield component
        for child in component.get("components", []):
            yield from walk(child)

    yield from walk(bom["metadata"]["component"])
    for component in bom.get("components", []):
        yield from walk(component)


if __name__ == "__main__":
    sys.exit(main(sys.argv))

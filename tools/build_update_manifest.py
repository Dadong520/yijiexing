#!/usr/bin/env python3
"""Build an update manifest from the actual signed experience APKs."""
import argparse
import hashlib
import json
import re
import subprocess
from pathlib import Path

ROLES = {
    "passenger": ("cn.hbzjhs.dc.passenger.cloud", "/download-passenger.apk"),
    "driver": ("cn.hbzjhs.dc.driver.cloud", "/download.apk"),
}
APK_LIMIT = 128 * 1024 * 1024


def entry(file, package, path, notes, tools, expected_signer):
    size = file.stat().st_size
    if not 0 < size <= APK_LIMIT:
        raise ValueError(f"APK size outside distribution limit: {file.name}")
    fields = subprocess.check_output([str(tools / "aapt"), "dump", "badging", str(file)], text=True)
    match = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'", fields, re.M)
    if not match or match.group(1) != package or "application-debuggable" in fields:
        raise ValueError(f"APK package or build type does not match: {file.name}")
    cert = subprocess.check_output([str(tools / "apksigner"), "verify", "--print-certs", str(file)], text=True)
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$", cert, re.M)
    if signers != [expected_signer]:
        raise ValueError(f"APK does not use the expected experience signature: {file.name}")
    with file.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    return dict(versionCode=int(match.group(2)), versionName=match.group(3), downloadPath=path,
                sha256=digest, bytes=size, notes=notes, forceUpdate=False)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--build-tools", type=Path, required=True)
    p.add_argument("--signer-sha256", required=True)
    p.add_argument("--output", type=Path, required=True)
    for role in ROLES:
        p.add_argument(f"--{role}", type=Path, required=True)
        p.add_argument(f"--{role}-notes", required=True)
        p.add_argument(f"--previous-{role}-code", type=int, required=True)
    a = p.parse_args()
    manifest = {}
    for role, (package, path) in ROLES.items():
        release = entry(getattr(a, role), package, path, getattr(a, role + "_notes"),
                        a.build_tools, a.signer_sha256)
        previous = getattr(a, "previous_" + role + "_code")
        if release["versionCode"] < previous:
            raise ValueError(f"{role} versionCode must not decrease")
        manifest[role] = release
    raw = (json.dumps(manifest, indent=2, ensure_ascii=False) + "\n").encode()
    if len(raw) > 64 * 1024:
        raise ValueError("manifest exceeds 64 KiB")
    a.output.write_bytes(raw)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Set TestFlight's "What to Test" text for uploaded builds.

    testflight_whats_new.py NOTES_FILE VERSION BUILD PLATFORM [PLATFORM ...]

PLATFORM is IOS or MAC_OS. For each one, waits for App Store Connect to finish
processing build VERSION (BUILD) of the app, then writes NOTES_FILE as its en-US
"What to Test" (betaBuildLocalizations.whatsNew).

Env: ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 (App Store Connect API key),
     BUNDLE_ID (default co.quantyr.clipit), WAIT_MINUTES (default 45).

Needs PyJWT with crypto support:  pip install 'pyjwt[crypto]'
A build that never shows up is a warning, not a failure: the release itself is done.
"""
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

import jwt

API = "https://api.appstoreconnect.apple.com/v1"
LOCALE = "en-US"
MAX_CHARS = 4000


def token():
    now = int(time.time())
    return jwt.encode(
        {"iss": os.environ["ASC_ISSUER_ID"], "iat": now, "exp": now + 15 * 60, "aud": "appstoreconnect-v1"},
        os.environ["ASC_KEY_P8"],
        algorithm="ES256",
        headers={"kid": os.environ["ASC_KEY_ID"], "typ": "JWT"},
    )


def call(method, path, params=None, body=None):
    url = API + path
    if params:
        url += "?" + urllib.parse.urlencode(params)
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Authorization", "Bearer " + token())
    if data is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            raw = resp.read()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        raise SystemExit(f"{method} {path} failed: HTTP {e.code} {e.read().decode(errors='replace')}")


def find_build(app_id, version, build, platform):
    res = call("GET", "/builds", {
        "filter[app]": app_id,
        "filter[version]": build,
        "filter[preReleaseVersion.version]": version,
        "filter[preReleaseVersion.platform]": platform,
        "limit": 1,
    })
    return res["data"][0] if res.get("data") else None


def wait_for_build(app_id, version, build, platform, deadline):
    while True:
        b = find_build(app_id, version, build, platform)
        state = b["attributes"].get("processingState") if b else None
        if state == "VALID":
            return b
        if state in ("FAILED", "INVALID"):
            print(f"::warning::{platform} build {version} ({build}) is {state}; not setting What to Test")
            return None
        if time.time() > deadline:
            print(f"::warning::{platform} build {version} ({build}) not ready in time "
                  f"(state: {state or 'not uploaded'}); set What to Test in App Store Connect by hand")
            return None
        print(f"{platform} {version} ({build}): {state or 'not visible yet'}, waiting…", flush=True)
        time.sleep(60)


def set_whats_new(build_id, notes):
    existing = call("GET", f"/builds/{build_id}/betaBuildLocalizations")
    for loc in existing.get("data", []):
        if loc["attributes"].get("locale") == LOCALE:
            call("PATCH", f"/betaBuildLocalizations/{loc['id']}", body={"data": {
                "type": "betaBuildLocalizations", "id": loc["id"],
                "attributes": {"whatsNew": notes},
            }})
            return
    call("POST", "/betaBuildLocalizations", body={"data": {
        "type": "betaBuildLocalizations",
        "attributes": {"locale": LOCALE, "whatsNew": notes},
        "relationships": {"build": {"data": {"type": "builds", "id": build_id}}},
    }})


def main():
    if len(sys.argv) < 5:
        raise SystemExit(__doc__)
    notes_file, version, build, *platforms = sys.argv[1:]
    with open(notes_file, encoding="utf-8") as f:
        notes = f.read().strip()
    if not notes:
        print("No release notes; nothing to do.")
        return
    if len(notes) > MAX_CHARS:
        print(f"::warning::Release notes are {len(notes)} characters; TestFlight keeps the first {MAX_CHARS}")
        notes = notes[:MAX_CHARS]

    bundle_id = os.environ.get("BUNDLE_ID", "co.quantyr.clipit")
    apps = call("GET", "/apps", {"filter[bundleId]": bundle_id, "limit": 1}).get("data")
    if not apps:
        raise SystemExit(f"No App Store Connect app with bundle id {bundle_id}")
    app_id = apps[0]["id"]

    deadline = time.time() + int(os.environ.get("WAIT_MINUTES", "45")) * 60
    for platform in platforms:
        b = wait_for_build(app_id, version, build, platform, deadline)
        if b:
            set_whats_new(b["id"], notes)
            print(f"Set What to Test for {platform} {version} ({build}).")


if __name__ == "__main__":
    main()

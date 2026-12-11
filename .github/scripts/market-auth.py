import json
import os
import sys
import urllib.error
import urllib.request

BASE = os.environ.get("EZYMARKET_BASE_URL", "https://ezyplatform.com")
TARGET = os.path.expanduser("~/.ezyplatform/credentials.json")


def fail(message):
    print("::error::" + message)
    sys.exit(1)


def main():
    raw = os.environ.get("EZY_MARKET_CREDENTIALS", "")
    if not raw.strip():
        fail("Secret EZY_MARKET_CREDENTIALS is empty or not set.")
    try:
        entry = json.loads(raw).get(BASE)
    except (ValueError, AttributeError):
        fail("Secret EZY_MARKET_CREDENTIALS is not the JSON of credentials.json.")
    token = entry.get("accessToken") if isinstance(entry, dict) else None
    if not token:
        fail("Secret EZY_MARKET_CREDENTIALS has no accessToken entry for %s." % BASE)
    print("::add-mask::" + token)
    os.makedirs(os.path.dirname(TARGET), exist_ok=True)
    fd = os.open(TARGET, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as handle:
        json.dump({BASE: entry}, handle)
    request = urllib.request.Request(
        BASE + "/api/v1/account/projects?limit=1",
        headers={"Authorization": "Bearer " + token, "User-Agent": "ezymarket-cli/1.0"},
    )
    try:
        urllib.request.urlopen(request, timeout=60).close()
    except urllib.error.HTTPError as error:
        if error.code == 401:
            fail(
                "The market token in EZY_MARKET_CREDENTIALS expired or was revoked. "
                "Run 'ezymarket.py login --force' locally and update the secret "
                "(see the Release section of the README)."
            )
        fail("Market answered HTTP %d when checking the token." % error.code)
    print("Market token is valid.")


if __name__ == "__main__":
    main()

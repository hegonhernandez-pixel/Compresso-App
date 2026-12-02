import json
from collections import Counter
from pathlib import Path
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[1]
ANDROID = ROOT / "android/app"
verified = ANDROID / "build/generated/catalog/catalog.json"
bundled = ANDROID / "src/main/assets/gabo-catalog.json"
items = json.loads(verified.read_text()) + json.loads(bundled.read_text())
ids = set()
totals = Counter()
for item in items:
    for entry in [item, *item.get("episodes", [])]:
        if not entry["name"].strip() or entry["id"] in ids:
            raise SystemExit(f"Invalid or duplicate catalog ID: {entry['id']}")
        ids.add(entry["id"])
        totals[entry["kind"]] += 1
        for field in ("url", "poster"):
            if entry.get(field):
                address = urlsplit(entry[field])
                if address.scheme != "https" or not address.hostname or address.username or address.password:
                    raise SystemExit(f"Invalid {field} for {entry['id']}")
        if entry.get("enabled") and not entry.get("url"):
            raise SystemExit(f"Missing media URL for {entry['id']}")
print(dict(totals))
print("Verified public sources:", sum(item["enabled"] for item in json.loads(verified.read_text())))

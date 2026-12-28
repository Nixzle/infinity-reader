"""Asks the public OSV database about every library that ships in the app. Fails on any known vulnerability."""
import json, sys, urllib.request

sbom = json.load(open(sys.argv[1]))
items = [(c["group"] + ":" + c["name"], c["version"]) for c in sbom["components"]]
body = json.dumps({"queries": [{"package": {"ecosystem": "Maven", "name": n}, "version": v} for n, v in items]}).encode()
req = urllib.request.Request("https://api.osv.dev/v1/querybatch", body, {"Content-Type": "application/json"})
results = json.load(urllib.request.urlopen(req, timeout=60))["results"]
found = [(n, v, [x["id"] for x in r["vulns"]]) for (n, v), r in zip(items, results) if r.get("vulns")]
print(f"{len(items)} libraries checked, {len(found)} with known problems")
for name, version, ids in found:
    for i in ids:
        v = json.load(urllib.request.urlopen(f"https://api.osv.dev/v1/vulns/{i}", timeout=60))
        fixed = sorted({e["fixed"] for a in v.get("affected", []) for r in a.get("ranges", []) for e in r.get("events", []) if "fixed" in e})
        print(f"{name} {version}: {i}, fixed in {', '.join(fixed) or 'nothing yet'}. {v.get('summary', '')}")
sys.exit(1 if found else 0)

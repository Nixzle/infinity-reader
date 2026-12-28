"""Asks the public OSV database about every library that ships in the app. Fails on any known vulnerability."""
import json, sys, urllib.request

sbom = json.load(open(sys.argv[1]))
items = [(c["group"] + ":" + c["name"], c["version"]) for c in sbom["components"]]
body = json.dumps({"queries": [{"package": {"ecosystem": "Maven", "name": n}, "version": v} for n, v in items]}).encode()
req = urllib.request.Request("https://api.osv.dev/v1/querybatch", body, {"Content-Type": "application/json"})
results = json.load(urllib.request.urlopen(req, timeout=60))["results"]
found = [(n, v, [x["id"] for x in r["vulns"]]) for (n, v), r in zip(items, results) if r.get("vulns")]
print(f"{len(items)} libraries checked, {len(found)} with known problems")
for f in found:
    print(*f)
sys.exit(1 if found else 0)

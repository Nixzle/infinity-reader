"""Compares gradle/libs.versions.toml with the newest stable release of each library."""
import re, tomllib, urllib.request

cat = tomllib.load(open("gradle/libs.versions.toml", "rb"))
rows = {l["module"]: cat["versions"][l["version"]["ref"]] for l in cat["libraries"].values() if "version" in l}
rows |= {p["id"] + ":" + p["id"] + ".gradle.plugin": cat["versions"][p["version"]["ref"]] for p in cat["plugins"].values()}
print("| Library | Here | Newest stable |\n|---|---|---|")
for module, here in sorted(rows.items()):
    group, name = module.split(":")
    for repo in ("https://dl.google.com/android/maven2", "https://repo.maven.apache.org/maven2"):
        try:
            xml = urllib.request.urlopen(f"{repo}/{group.replace('.', '/')}/{name}/maven-metadata.xml", timeout=20).read().decode()
        except OSError:
            continue
        stable = [v for v in re.findall(r"<version>([^<]+)</version>", xml) if re.fullmatch(r"[\d.]+", v)]
        if stable:
            newest = max(stable, key=lambda v: [int(x) for x in v.split(".")])
            if newest != here:
                print(f"| {module} | {here} | {newest} |")
            break

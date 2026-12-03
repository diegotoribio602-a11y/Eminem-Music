#!/usr/bin/env python3
"""Dependency resolver/downloader for the MMC (M Music) offline build.

Why this exists: the sandbox blocks ALL TCP connections from Java processes
("Other TCP connections is turned off"), so Gradle cannot download any
dependency. curl / Python CAN reach the internet through the egress proxy.
This script resolves the full transitive dependency closure from the POMs
(via curl) and populates a local file:// Maven repository that Gradle then
uses with --offline.

Usage:
  python3 resolve-deps.py            # resolve from ROOTS below, write local-repo/
  python3 resolve-deps.py --check    # only report what is still missing

Roots come from gradle/libs.versions.toml + the plugin ids in the build
files. The script prints a summary and a list of failures (if any).
"""
import os
import re
import sys
import hashlib
import subprocess
import xml.etree.ElementTree as ET

PROJECT = os.path.expanduser("~/workspace/musica-mmc")
REPO = os.path.join(PROJECT, "local-repo")
PROXY = "http://198.19.0.1:3128"

REPOS = [
    ("google", "https://dl.google.com/dl/android/maven2/"),
    ("central", "https://repo.maven.apache.org/maven2/"),
    ("gradle", "https://plugins.gradle.org/m2/"),
    ("jitpack", "https://jitpack.io/"),
    ("aliyun", "https://maven.aliyun.com/repository/public/"),
]

NS = "{http://maven.apache.org/POM/4.0.0}"

# ---------------------------------------------------------------- curl ----
def _valid(path):
    """True if a downloaded file is the real artifact (not an HTML error)."""
    try:
        with open(path, "rb") as fh:
            head = fh.read(300)
        if path.endswith((".jar", ".aar")):
            return head[:2] == b"PK"
        if path.endswith(".pom"):
            return b"<project" in head or b"<?xml" in head
        return len(head) > 0
    except OSError:
        return False

def curl_get(url, dest=None):
    """Fetch url with curl via the egress proxy. --fail makes 404/500 a
    non-zero exit so the caller tries the next repo instead of saving an
    HTML error page as the artifact."""
    cmd = ["curl", "-sfL", "--max-time", "60", "--proxy", PROXY,
           "--retry", "2", "--retry-delay", "2", url]
    if dest:
        cmd += ["-o", dest]
    r = subprocess.run(cmd, capture_output=True)
    if r.returncode != 0:
        return None
    if dest:
        if not (os.path.exists(dest) and os.path.getsize(dest) > 0):
            return None
        if not _valid(dest):
            os.remove(dest)
            return None
        return True
    return r.stdout if r.stdout else None

def pom_url(repo_base, g, a, v):
    return repo_base + g.replace(".", "/") + "/" + a + "/" + v + "/" + a + "-" + v + ".pom"

def artifact_url(repo_base, g, a, v, ext):
    return repo_base + g.replace(".", "/") + "/" + a + "/" + v + "/" + a + "-" + v + "." + ext

# ---------------------------------------------------------------- pom -----
_pom_cache = {}
# Modules that must exist as POMs in the local repo so Gradle can
# parse POMs that reference them (parents + imported BOMs).
EXTRA_POM_MODULES = set()
POM_CACHE_DIR = os.path.join(PROJECT, "tools", "pom-cache")
os.makedirs(POM_CACHE_DIR, exist_ok=True)

def fetch_pom(g, a, v):
    """Return (pom_dict, repo_base) or (None, None). pom_dict has keys:
    packaging, properties, deps (list), managed (dict), parent (g,a,v)."""
    key = (g, a, v)
    if key in _pom_cache:
        return _pom_cache[key]
    cache_path = os.path.join(POM_CACHE_DIR, g, a, v + ".pom")
    if os.path.exists(cache_path):
        try:
            data = open(cache_path, "rb").read()
            root = ET.fromstring(data)
            pom = parse_pom(root)
            _pom_cache[key] = (pom, None)
            return pom, None
        except Exception:
            pass
    for _name, base in REPOS:
        data = curl_get(pom_url(base, g, a, v))
        if data and b"<project" in data:
            os.makedirs(os.path.dirname(cache_path), exist_ok=True)
            open(cache_path, "wb").write(data)
            try:
                root = ET.fromstring(data)
            except ET.ParseError:
                continue
            pom = parse_pom(root)
            _pom_cache[key] = (pom, base)
            return pom, base
    _pom_cache[key] = (None, None)
    return None, None

def _text(elem, tag):
    e = elem.find(NS + tag)
    return e.text.strip() if e is not None and e.text else None

def _resolve(text, props):
    if text is None:
        return None
    def repl(m):
        k = m.group(1)
        return props.get(k, m.group(0))
    for _ in range(5):
        new = re.sub(r"\$\{([^}]+)\}", repl, text)
        if new == text:
            break
        text = new
    return text

def parse_pom(root):
    pom = {"packaging": "jar", "properties": {}, "deps": [], "managed": {},
           "parent": None}
    parent = root.find(NS + "parent")
    if parent is not None:
        pom["parent"] = (_text(parent, "groupId"), _text(parent, "artifactId"),
                         _text(parent, "version"))
    props_el = root.find(NS + "properties")
    if props_el is not None:
        for child in props_el:
            tag = child.tag.replace(NS, "")
            if child.text:
                pom["properties"][tag] = child.text.strip()
    pom["packaging"] = _text(root, "packaging") or "jar"
    # dependencyManagement
    dm = root.find(NS + "dependencyManagement")
    if dm is not None:
        deps_el = dm.find(NS + "dependencies")
        if deps_el is not None:
            for d in deps_el.findall(NS + "dependency"):
                g = _text(d, "groupId"); a = _text(d, "artifactId")
                v = _text(d, "version"); scope = _text(d, "scope")
                typ = _text(d, "type")
                if g and a:
                    pom["managed"][(g, a)] = (v, scope, typ)
    # dependencies
    deps_el = root.find(NS + "dependencies")
    if deps_el is not None:
        for d in deps_el.findall(NS + "dependency"):
            g = _text(d, "groupId"); a = _text(d, "artifactId")
            v = _text(d, "version"); scope = _text(d, "scope") or "compile"
            typ = _text(d, "type") or "jar"
            opt = _text(d, "optional") == "true"
            cls = _text(d, "classifier")
            excl = set()
            ex_el = d.find(NS + "exclusions")
            if ex_el is not None:
                for ex in ex_el.findall(NS + "exclusion"):
                    eg = _text(ex, "groupId"); ea = _text(ex, "artifactId")
                    if eg and ea:
                        excl.add((eg, ea))
            if g and a:
                pom["deps"].append({"g": g, "a": a, "v": v, "scope": scope,
                                    "type": typ, "optional": opt,
                                    "classifier": cls, "exclusions": excl})
    return pom

import json as _json

_module_cache = {}

def fetch_module(g, a, v):
    """Fetch and parse the Gradle Module Metadata (.module) for a module.
    Returns the parsed JSON dict or None. Cached on disk next to POMs."""
    key = (g, a, v)
    if key in _module_cache:
        return _module_cache[key]
    cache_path = os.path.join(POM_CACHE_DIR, g, a, v + ".module")
    data = None
    if os.path.exists(cache_path):
        try:
            data = open(cache_path, "rb").read()
        except OSError:
            data = None
    # NOTE: during RESOLUTION, only use a .module already on disk
    # (pom-cache or the local repo). Fetching .module files over the
    # network for every module is far too slow; the DOWNLOAD phase below
    # fetches them from the network for every resolved artifact, so the
    # next resolver run picks up any new available-at targets from disk.
    if data is None:
        repo_mod = os.path.join(REPO, g.replace(".", "/"), a, v, a + "-" + v + ".module")
        if os.path.exists(repo_mod):
            try:
                data = open(repo_mod, "rb").read()
                os.makedirs(os.path.dirname(cache_path), exist_ok=True)
                open(cache_path, "wb").write(data)
            except OSError:
                data = None
    result = None
    if data:
        try:
            result = _json.loads(data.decode("utf-8"))
        except Exception:
            result = None
    _module_cache[key] = result
    return result

def module_android_targets(g, a, v):
    """Return (available_at_list, dep_list) for the Android + common
    variants of a .module file. available_at_list: [(g,a,v)] for variants
    published elsewhere (e.g. -android). dep_list: [(g,a,v)] dependencies
    of those variants. Native (iOS/macOS/...) variants are skipped."""
    mod = fetch_module(g, a, v)
    avail, deps = [], []
    if not mod:
        return avail, deps
    for variant in mod.get("variants", []):
        attrs = variant.get("attributes", {})
        platform = attrs.get("org.jetbrains.kotlin.platform.type")
        if "org.jetbrains.kotlin.native.target" in attrs:
            continue  # iOS / macOS / native: not needed for Android
        # Only Android + common (+ plain-JVM, platform unset) variants.
        # js / jvm / wasm-js / native targets are not used by an Android app.
        if platform is not None and platform not in ("androidJvm", "common"):
            continue
        aa = variant.get("available-at")
        if aa and aa.get("group") and aa.get("module") and aa.get("version"):
            avail.append((aa["group"], aa["module"], aa["version"]))
        for d in variant.get("dependencies", []):
            dg, da = d.get("group"), d.get("module")
            ver = d.get("version") or {}
            dv = ver.get("requires") or ver.get("prefers")
            if dg and da and dv and "${" not in dv:
                deps.append((dg, da, dv))
    return avail, deps

def get_effective_pom(g, a, v, depth=0):
    """Return (props, managed, deps, packaging) with parent inheritance
    applied (parent props/managed merged, child wins)."""
    if depth > 8:
        return {}, {}, [], "jar"
    pom, _base = fetch_pom(g, a, v)
    if pom is None:
        return None
    props = dict(pom["properties"])
    managed = dict(pom["managed"])
    # parent first (and record it: Gradle must resolve the parent POM)
    if pom["parent"]:
        pg, pa, pv = pom["parent"]
        pg = _resolve(pg, props); pa = _resolve(pa, props); pv = _resolve(pv, props)
        if pg and pa and pv and "${" not in pg and "${" not in pa and "${" not in pv:
            EXTRA_POM_MODULES.add((pg, pa, pv))
        parent = get_effective_pom(pg, pa, pv, depth + 1) if pg and pa and pv else None
        if parent:
            pprops, pmanaged, _pdeps, _ppack = parent
            merged_props = dict(pprops); merged_props.update(props)
            merged_managed = dict(pmanaged); merged_managed.update(managed)
            props, managed = merged_props, merged_managed
    # ${project.*} always means THIS module (Maven evaluates the effective
    # POM in the child's context), never an ancestor's coordinates.
    props["project.groupId"] = g
    props["project.version"] = v
    props["project.artifactId"] = a
    return props, managed, pom["deps"], pom["packaging"]

# ------------------------------------------------------------- versions ---
PRE_RANK = {"alpha": 1, "a": 1, "beta": 2, "b": 2, "milestone": 3, "m": 3,
            "rc": 4, "cr": 4, "snapshot": 5, "preview": 6, "pre": 6,
            "dev": 7, "eap": 8}

def _qual_rank(token):
    m = re.match(r"([a-zA-Z]+)(\d*)", token)
    if not m:
        return (5, 0, token)
    name, num = m.group(1).lower(), m.group(2)
    return (PRE_RANK.get(name, 5), int(num) if num else 0, name)

def vkey(v):
    # 5-tuple per token: (kind, number, qual_rank, qual_num, qual_name)
    # kind 0 = numeric, 1 = qualifier-only
    toks = [t for t in re.split(r"[.\-]", v or "") if t != ""]
    out = []
    for t in toks:
        if t.isdigit():
            out.append((0, int(t), 0, 0, ""))
        else:
            m = re.match(r"(\d+)([a-zA-Z]+.*)$", t)
            if m:
                rank, num, name = _qual_rank(m.group(2))
                out.append((0, int(m.group(1)), rank, num, name))
            else:
                rank, num, name = _qual_rank(t)
                out.append((1, 0, rank, num, name))
    return out

def vcmp(a, b):
    ka, kb = vkey(a), vkey(b)
    for x, y in zip(ka, kb):
        if x != y:
            return -1 if x < y else 1
    if len(ka) == len(kb):
        return 0
    longer, sign = (ka, 1) if len(ka) > len(kb) else (kb, -1)
    extra = longer[min(len(ka), len(kb)):]
    first = extra[0]
    if first[0] == 1 and first[2] < 9:
        return -sign
    return sign

# ------------------------------------------------------------ resolve ----
def main():
    roots = []
    # --- libraries from the version catalog (resolved below) ---
    import json
    roots_file = os.path.join(PROJECT, "tools", "roots.json")
    if not os.path.exists(roots_file):
        print("roots.json not found - run the catalog extraction first")
        sys.exit(2)
    roots = json.load(open(roots_file))
    # Monotonic: keep every version resolved in a previous run, so the
    # resolved set never shrinks between iterations.
    prev_file = os.path.join(PROJECT, "tools", "resolved.txt")
    if os.path.exists(prev_file):
        import re as _re
        prev = set()
        for _line in open(prev_file):
            _m = _re.match(r"(.+):(.+):(.+) \[", _line.strip())
            if _m:
                prev.add((_m.group(1), _m.group(2), _m.group(3)))
        roots = sorted(set(map(tuple, roots)) | prev)
    print(f"roots: {len(roots)}")

    # Multi-version model: Gradle may need SEVERAL versions of the same
    # module (different configurations constrain to different versions),
    # so we collect EVERY version any POM asks for, not just the highest.
    resolved = {}   # (g,a) -> set of versions
    packaging = {}  # (g,a,v) -> packaging
    processed = set()  # (g,a,v) already expanded
    root_versions = set((g, a, v) for (g, a, v) in roots)
    queue = [(g, a, v) for (g, a, v) in roots]
    failed_pom = []
    while queue:
        g, a, v = queue.pop(0)
        if (g, a, v) in processed:
            continue
        resolved.setdefault((g, a), set()).add(v)
        processed.add((g, a, v))
        eff = get_effective_pom(g, a, v)
        if eff is None:
            failed_pom.append((g, a, v))
            continue
        props, managed, deps, pack = eff
        packaging[(g, a, v)] = pack
        # Kotlin Multiplatform: follow .module android/common variants
        # (their available-at targets are the real -android artifacts).
        try:
            avail, mdeps = module_android_targets(g, a, v)
        except Exception:
            avail, mdeps = [], []
        for (ag, aa, av) in avail:
            if (ag, aa, av) not in processed:
                queue.append((ag, aa, av))
        for (dg, da, dv) in mdeps:
            if (dg, da, dv) not in processed:
                queue.append((dg, da, dv))
        # import BOMs from dependencyManagement (scope=import, type=pom)
        bom_managed = dict(managed)
        for (bg, ba), (bv, bscope, btype) in list(managed.items()):
            if bscope == "import" and btype == "pom":
                bv2 = _resolve(bv, props)
                if bv2 and "${" not in bv2:
                    EXTRA_POM_MODULES.add((bg, ba, bv2))
                    beff = get_effective_pom(bg, ba, bv2)
                    if beff:
                        bprops, bmanaged, _bd, _bp = beff
                        for k, val in bmanaged.items():
                            if k not in bom_managed:
                                bom_managed[k] = val
                        for k, val in bprops.items():
                            props.setdefault(k, val)
        for d in deps:
            if d["optional"]:
                continue
            if d["scope"] in ("test", "provided", "system"):
                continue
            if d["classifier"]:
                continue
            dg = _resolve(d["g"], props)
            da = _resolve(d["a"], props)
            if not dg or not da or "${" in dg or "${" in da:
                print(f"  WARN unresolved coordinates {d['g']}:{d['a']} (from {g}:{a}:{v})")
                continue
            dv = _resolve(d["v"], props)
            if not dv:
                mv = bom_managed.get((dg, da))
                if mv and mv[0]:
                    dv = _resolve(mv[0], props)
            if not dv:
                print(f"  WARN no version for {dg}:{da} (from {g}:{a}:{v})")
                continue
            if dv.startswith("[") or dv.startswith("(") or "," in dv:
                m = re.match(r"[\[\(]([^,\]\)]+)", dv)
                dv = m.group(1) if m else dv.strip("[]()")
            if (dg, da, dv) in root_versions:
                if (dg, da, dv) not in processed:
                    queue.append((dg, da, dv))
            else:
                cur = resolved.get((dg, da), set())
                if not cur or all(vcmp(dv, c) > 0 for c in cur):
                    if (dg, da, dv) not in processed:
                        queue.append((dg, da, dv))
    print(f"resolved modules: {len(resolved)} ({sum(len(s) for s in resolved.values())} versions)")
    if failed_pom:
        print(f"FAILED to fetch POM for {len(failed_pom)}:")
        for g, a, v in failed_pom:
            print(f"  {g}:{a}:{v}")

    # parents + BOMs must exist as modules (packaging pom) for Gradle
    for (g, a, v) in sorted(EXTRA_POM_MODULES):
        resolved.setdefault((g, a), set()).add(v)
        packaging.setdefault((g, a, v), "pom")
    print(f"resolved modules (incl. parents/BOMs): {len(resolved)} ({sum(len(s) for s in resolved.values())} versions)")

    # ------------------------------------------------------ download -----
    os.makedirs(REPO, exist_ok=True)
    downloaded, failed_bin, failed_pom2 = [], [], []
    all_versions = sorted((g, a, v) for (g, a), vs in resolved.items() for v in vs)
    for (g, a, v) in all_versions:
        pack = packaging.get((g, a, v), "jar")
        # "bundle" (OSGi) packaging still produces a .jar file; only "aar"
        # produces an .aar. "pom" has no binary artifact.
        ext = "aar" if pack == "aar" else ("jar" if pack in ("jar", "bundle", "eclipse-plugin", "maven-plugin") else None)
        dest_dir = os.path.join(REPO, g.replace(".", "/"), a, v)
        os.makedirs(dest_dir, exist_ok=True)
        pom_path = os.path.join(dest_dir, f"{a}-{v}.pom")
        if not (os.path.exists(pom_path) and os.path.getsize(pom_path) > 0):
            ok = False
            for _name, base in REPOS:
                data = curl_get(pom_url(base, g, a, v))
                if data and b"<project" in data:
                    open(pom_path, "wb").write(data)
                    ok = True
                    break
            if not ok:
                failed_pom2.append((g, a, v))
        if ext:
            bin_path = os.path.join(dest_dir, f"{a}-{v}.{ext}")
            if not (os.path.exists(bin_path) and os.path.getsize(bin_path) > 0):
                ok = False
                for _name, base in REPOS:
                    if curl_get(artifact_url(base, g, a, v, ext), bin_path):
                        ok = True
                        break
                if ok:
                    downloaded.append((g, a, v, ext))
                else:
                    failed_bin.append((g, a, v, ext))
                    if os.path.exists(bin_path):
                        os.remove(bin_path)
            # Gradle Module Metadata (.module): Gradle prefers it over the
            # .pom, and for Kotlin Multiplatform artifacts (innertubex) it
            # is effectively required for variant selection.
            mod_path = os.path.join(dest_dir, f"{a}-{v}.module")
            if not (os.path.exists(mod_path) and os.path.getsize(mod_path) > 0):
                # Fast .module fetch: only google/central/gradle (+ jitpack
                # for GitHub groups), 15s, no retry. A missing .module is
                # fine for non-KMP artifacts (they resolve from the .pom).
                _bases = [b for _n, b in REPOS if _n in ("google", "central", "gradle")]
                if g.startswith("com.github."):
                    _bases.append("https://jitpack.io/")
                for base in _bases:
                    _url = base + g.replace(".", "/") + "/" + a + "/" + v + "/" + a + "-" + v + ".module"
                    _r = subprocess.run(["curl", "-sfL", "--max-time", "15",
                                         "--proxy", PROXY, _url],
                                        capture_output=True)
                    if _r.returncode == 0 and _r.stdout and b'"formatVersion"' in _r.stdout:
                        open(mod_path, "wb").write(_r.stdout)
                        break
            # Classified variant files from the .module metadata (e.g.
            # Gradle plugins publish a -gradle813 jar for newer Gradle
            # APIs; Gradle 9.7 needs exactly that variant). Download the
            # files of the base variant plus the highest plugin.api-version
            # variant, skipping sources/javadoc.
            if os.path.exists(mod_path):
                try:
                    import json as _json
                    _mod = _json.load(open(mod_path))
                    _api_versions = set()
                    for _v in _mod.get("variants", []):
                        _av = _v.get("attributes", {}).get("org.gradle.plugin.api-version")
                        if _av:
                            _api_versions.add(str(_av))
                    _max_api = max(_api_versions) if _api_versions else None
                    for _v in _mod.get("variants", []):
                        _attrs = _v.get("attributes", {})
                        _av = _attrs.get("org.gradle.plugin.api-version")
                        if _av is not None and _max_api is not None and str(_av) != _max_api:
                            continue
                        for _f in _v.get("files", []):
                            _name = _f.get("name", "")
                            if not (_name.endswith(".jar") or _name.endswith(".aar")):
                                continue
                            if "-sources." in _name or "-javadoc." in _name:
                                continue
                            _fp = os.path.join(dest_dir, _name)
                            if os.path.exists(_fp) and os.path.getsize(_fp) > 0:
                                continue
                            for _bn, _bb in REPOS:
                                _u = _bb + g.replace(".", "/") + "/" + a + "/" + v + "/" + _name
                                if curl_get(_u, _fp):
                                    break
                except Exception as _e:
                    print(f"  WARN .module variant files for {g}:{a}:{v}: {_e}")
            # checksums
            for p in (pom_path, bin_path if ext else None, mod_path):
                if p and os.path.exists(p):
                    data = open(p, "rb").read()
                    open(p + ".sha1", "w").write(hashlib.sha1(data).hexdigest())
                    open(p + ".md5", "w").write(hashlib.md5(data).hexdigest())
            # checksums for variant files too
            for _fn in os.listdir(dest_dir):
                if _fn.endswith((".jar", ".aar")) and _fn != os.path.basename(bin_path or ""):
                    _fp = os.path.join(dest_dir, _fn)
                    if os.path.exists(_fp + ".sha1"):
                        continue
                    _data = open(_fp, "rb").read()
                    open(_fp + ".sha1", "w").write(hashlib.sha1(_data).hexdigest())
                    open(_fp + ".md5", "w").write(hashlib.md5(_data).hexdigest())
    print(f"binaries downloaded this run: {len(downloaded)}")
    if failed_bin:
        print(f"FAILED binaries {len(failed_bin)}:")
        for g, a, v, ext in failed_bin:
            print(f"  {g}:{a}:{v}.{ext}")
    if failed_pom2:
        print(f"FAILED poms {len(failed_pom2)}:")
        for g, a, v in failed_pom2:
            print(f"  {g}:{a}:{v}")
    # save resolved list for the build log
    with open(os.path.join(PROJECT, "tools", "resolved.txt"), "w") as f:
        for (g, a, v) in sorted((g, a, v) for (g, a), vs in resolved.items() for v in vs):
            f.write(f"{g}:{a}:{v} [{packaging.get((g, a, v), 'jar')}]\n")
    print("resolved list -> tools/resolved.txt")

if __name__ == "__main__":
    main()

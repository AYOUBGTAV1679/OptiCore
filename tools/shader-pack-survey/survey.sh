#!/usr/bin/env bash
# Runs OptiCore's shader-pack analysis over two real open-source packs and compiles every program with glslangValidator.
# Needs: bash scripts/run-cache-tests.sh already run, curl, unzip, python3, glslangValidator (apt: glslang-tools).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
CLASSES="$ROOT/build/cache-test-classes"
WORK="${WORK:-/tmp/opticore-pack-survey}"
mkdir -p "$WORK/tools" "$WORK/packs"
javac -cp "$CLASSES" -d "$WORK/tools" "$ROOT"/tools/shader-pack-survey/*.java

fetch() {  # name url
  [ -d "$WORK/packs/$1" ] || { curl -sL -m 180 -o "$WORK/$1.zip" "$2" && mkdir -p "$WORK/packs/$1" && unzip -q -o "$WORK/$1.zip" -d "$WORK/packs/$1"; }
  ls -d "$WORK/packs/$1"/*/ | head -1
}
PHOTON="$(fetch photon https://codeload.github.com/sixthsurge/photon/zip/refs/heads/main)"
COMPLEMENTARY="$(fetch complementary https://codeload.github.com/ComplementaryDevelopment/ComplementaryReimagined/zip/refs/heads/main)"

for pair in "photon:$PHOTON" "complementary:$COMPLEMENTARY"; do
  name="${pair%%:*}"; dir="${pair#*:}"
  echo "################ $name"
  java -cp "$CLASSES:$WORK/tools" FullSurvey "$dir" 2>&1 | grep -v -E 'JAVA_TOOL|Picked up'
  rm -rf "$WORK/dump/$name" "$WORK/dump2/$name"
  java -cp "$CLASSES:$WORK/tools" DumpPrograms "$dir" "$WORK/dump/$name" 2>&1 | grep -v -E 'JAVA_TOOL|Picked up'
done

# glslang only accepts backslash line continuation from GLSL 4.20 or with this extension; real drivers accept it everywhere.
# So for this check only, add the extension after #version. Stages without any #version are reported, not guessed.
python3 - "$WORK" <<'PY'
import glob, os, re, subprocess, sys, collections
work = sys.argv[1]
for pack in ("photon", "complementary"):
    files = sorted(glob.glob(f"{work}/dump/{pack}/*.vert") + glob.glob(f"{work}/dump/{pack}/*.frag"))
    versioned = no_version = ok = 0
    firsts = collections.Counter()
    for f in files:
        s = open(f).read()
        m = re.search(r"^[ \t]*#[ \t]*version[^\n]*\n", s, re.M)
        if not m:
            no_version += 1
            continue
        versioned += 1
        patched = s[:m.end()] + "#extension GL_ARB_shading_language_420pack : enable\n" + s[m.end():]
        tmp = f + ".check" + os.path.splitext(f)[1]
        open(tmp, "w").write(patched)
        r = subprocess.run(["glslangValidator", tmp], capture_output=True, text=True)
        os.remove(tmp)
        if r.returncode == 0:
            ok += 1
        else:
            errs = [l for l in r.stdout.splitlines() if l.startswith("ERROR") and "compilation errors" not in l and "terminated" not in l]
            firsts[re.sub(r"\d+", "N", re.sub(r"^ERROR: [^:]+:\d+: ", "", errs[0]))[:100] if errs else "(no message)"] += 1
    print(f"{pack}: {len(files)} stages, {no_version} without #version (not judged), {versioned} judged, {ok} compile ({100*ok//max(1,versioned)}%)")
    for message, count in firsts.most_common(8):
        print(f"    {count:3d} x {message}")
PY

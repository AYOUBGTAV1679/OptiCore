#!/usr/bin/env python3
"""Verify the built mod JAR contains the classes and resources OptiCore needs, and no banned dependencies.

Usage: check-jar-contents.py [--self-test] [jar]
Without a jar argument the first non-sources JAR under build/libs is checked.
"""
import sys
import tempfile
from pathlib import Path
from zipfile import ZipFile

REQUIRED = [
    "META-INF/mods.toml", "pack.mcmeta", "opticore.mixins.json", "opticore.refmap.json",
    "dev/opticore/OptiCore.class",
    "dev/opticore/ctm/CtmTileLayout.class", "dev/opticore/ctm/CtmUvRemapper.class",
    "dev/opticore/ctm/CtmRuleCompiler.class", "dev/opticore/ctm/CtmFaceTileResolver.class",
    "dev/opticore/client/ctm/CtmBakedModel.class", "dev/opticore/client/ctm/CtmModelEvents.class",
    "dev/opticore/client/ctm/CtmTilesSpriteSource.class",
    "dev/opticore/cache/ContentHash64.class", "dev/opticore/cache/RebuildRedundancyTracker.class",
    "dev/opticore/light/DynamicLightSnapshot.class", "dev/opticore/client/DynamicLightController.class",
    "dev/opticore/mixin/LevelRendererDynamicLightMixin.class",
    "dev/opticore/diagnostics/SettingsAdvisor.class", "dev/opticore/client/OptiCoreDiagnosticsScreen.class",
    "assets/minecraft/atlases/blocks.json",
    "assets/opticore/lang/en_us.json", "assets/opticore/lang/ar_sa.json",
]
BANNED_FRAGMENTS = ["embeddium", "oculus"]


def check(jar_path: Path) -> list[str]:
    errors = []
    with ZipFile(jar_path) as jar:
        names = set(jar.namelist())
    for entry in REQUIRED:
        if entry not in names:
            errors.append(f"{jar_path.name}: missing {entry}")
    for name in names:
        low = name.lower()
        if any(fragment in low for fragment in BANNED_FRAGMENTS):
            errors.append(f"{jar_path.name}: banned dependency content {name}")
    return errors


def self_test() -> int:
    with tempfile.TemporaryDirectory() as tmp:
        good = Path(tmp) / "good.jar"
        with ZipFile(good, "w") as z:
            for entry in REQUIRED:
                z.writestr(entry, "x")
        assert check(good) == [], "complete jar must pass"
        missing = Path(tmp) / "missing.jar"
        with ZipFile(missing, "w") as z:
            for entry in REQUIRED[1:]:
                z.writestr(entry, "x")
        assert any("mods.toml" in e for e in check(missing)), "missing entry must be reported"
        banned = Path(tmp) / "banned.jar"
        with ZipFile(banned, "w") as z:
            for entry in REQUIRED:
                z.writestr(entry, "x")
            z.writestr("org/embeddium/Thing.class", "x")
        assert any("banned" in e for e in check(banned)), "banned content must be reported"
    print("check-jar-contents self-test: OK")
    return 0


def main(argv: list[str]) -> int:
    if "--self-test" in argv:
        return self_test()
    args = [a for a in argv if not a.startswith("--")]
    if args:
        jar = Path(args[0])
    else:
        jars = sorted(p for p in Path("build/libs").glob("*.jar") if not p.name.endswith(("-sources.jar", "-javadoc.jar")))
        if not jars:
            print("No JAR found under build/libs")
            return 1
        jar = jars[0]
    errors = check(jar)
    for e in errors:
        print(e)
    print(f"jar content check for {jar.name}: {'FAILED' if errors else 'OK'}")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

# CTM pack check

Runs OptiCore's rule catalog, compiler and block index over a folder of real `optifine/ctm` rule files and reports how many
are usable, why the others are not, and whether every tile PNG a usable rule names exists on disk. It needs no Minecraft.

```
bash scripts/run-cache-tests.sh                       # builds build/cache-test-classes
javac -cp build/cache-test-classes -d /tmp/packcheck tools/ctm-pack-check/PackCheck.java
java  -cp build/cache-test-classes:/tmp/packcheck PackCheck <path to assets/<ns>/optifine/ctm> [keys,to,strip]
```
The optional second argument removes the named keys from every file before checking (for example
`resourceCondition,matchBlock`), to see what a pack would do without keys OptiFine itself does not define.

This checks rule parsing and tile files only. It cannot show that a rule looks right in the game.

Result on the 83 rule files in Continuity's bundled Programmer Art pack (checked 2026-12-07): as shipped 0 of 83 usable, all
rejected only because of the Continuity-specific `resourceCondition` key (two also carry a misspelt `matchBlock`); with those two
keys removed 83 of 83 usable, 3,287 of 3,287 tile files present, 39 blocks covered. Methods in that pack: ctm 69, horizontal 10, top 4.

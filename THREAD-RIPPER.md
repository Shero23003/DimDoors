# Dimensional Doors: Thread Ripper fork (Minecraft 1.20.1)

Base: DimensionalDevelopment/DimDoors, `1.20.1-multiplatform`, commit
`22eb5a58b242966b76340ee95e5dd75eeed32412` (5.4.4). This fork remains GPLv3;
see LICENSE.md. The mod ID and the original Rift Blade item ID are unchanged. Thread Ripper has a separate item ID.

## Build

Use a full JDK 17 and an internet connection to the upstream Gradle repositories:

    ./gradlew :forge:build

or:

    ./gradlew :fabric:build

The remapped jars should be under forge/build/libs or fabric/build/libs. Do
not use the upstream mod and this fork together. Install the same fork on
the server and every client, together with the required upstream dependencies.

Build tooling is pinned to Architectury Plugin 3.4.164, Architectury Loom
1.5.391, Forge 47.1.47, and Gradle 8.3 (with a verified distribution checksum).
Both Gradle plugins resolved and initialized under JDK 17. The development
workspace then refused the Unix-domain socket probe performed by Loom
during configuration, before Minecraft compilation. The full mod has
therefore not been compiled or tested in Minecraft in this workspace.

On a normal Linux installation, run the build commands above. If a Gradle
dependency fails to resolve, check the network and certificate configuration
of your machine, rather than disabling certificate validation. Do not deploy
on a valuable world until tested on a copy.

All 17 modified/new Java files were syntax-parsed with JDK 17, and the
numeric smoke tests passed using a full JDK 17. The numeric test can run
independently of Minecraft:

    mkdir -p /tmp/rift-tests
    javac --release 17 -d /tmp/rift-tests common/src/main/java/org/dimdev/dimdoors/block/entity/RiftRules.java tests/RiftRulesSmokeTest.java
    java -ea -cp /tmp/rift-tests RiftRulesSmokeTest

## Controls

The original Rift Blade (dimdoors:rift_blade) retains its upstream
100 durability, melee stats, teleport attack and temporary-door ability.
Thread Ripper (dimdoors:thread_ripper) has 250 durability and stronger melee
damage. Craft it in the tesselating loom from a Rift Blade, stable fabric,
and a netherite ingot. Existing items with the rift_blade ID become ordinary
Rift Blades again; an old blade with more than 100 damage may break on use.
The following controls apply specifically to Thread Ripper.

* Right click without sneaking while targeting a creature: teleport behind it. If no safe position exists behind it, teleportation fails.
* Right click while targeting an exposed rift: open a temporary walk-through portal, like the original Rift Blade. Walking through it restores the detached rift; its destination, size, stabilization and return anchor are preserved.
* Sneak + right click, regardless of the target: escape to your private pocket
  and leave an unstable white rift at your previous position if it is air. Snow, flowers, grass and all other blocks are preserved; if the feet block is occupied, the rift prefers clear air directly above it in the same column, using nearby clear space only as a fallback.
  The existing pocket exit returns to that position if the anchor survives.
  Other players entering that tear do not get access to your pocket.
* Combat teleports require a collision-free landing with solid ground. A
  normal move costs one durability; pocket escape costs five. The default
  cooldown is two seconds.

Unstable tears independently roll a destination on every crossing: 40% Overworld,
30% Nether, 15% End, and 15% Limbo. A random safe landing is searched within
1,000 blocks of the entrant's equivalent coordinates in that dimension (the
configurable unstableRiftSearchRadius). Nether arrivals use interior terrain,
not the bedrock roof. The search continues until a valid landing is found, rejecting
void, liquid and obstructed landings and never rerolling the chosen dimension.
One candidate chunk is processed per five server ticks across all pending searches.
The entrant remains in their original dimension while searching. Searches are
cancelled if the entrant dies, disconnects, changes dimension, or the server
stops. Optionally enable unstableRiftExpandSearch to double the radius after
each 64 unsuccessful attempts (up to 100,000 blocks). Closing a return anchor
before its owner leaves the pocket can strand the owner in Limbo, consistent
with upstream pocket exits.

## Catastrophes and tools

| Size (internal units) | Stage | Remover / Stabilizer | Mk. II tools |
| --- | --- | --- | --- |
| 0–14.99 | Minor | Yes | Yes |
| 15–59.99 | Unstable | Yes | Yes |
| 60–119.99 | Devouring | Yes | Yes |
| 120–239.99 | Critical | No | Yes |
| 240–600 | Catastrophic | No | Yes |

Thread Ripper never seals or stabilizes rifts. The remover marks a rift as closing; it shrinks
over time, without eating or pulling anything. Stabilizers stop natural
growth, consumption, attraction, merging and contribution to instability.
Mk. II removers and stabilizers work up to the configured maximum.

Recipes: place a standard tool in the middle of the crafting grid, stable
fabric above and below, and netherite ingots (remover) or nether stars
(stabilizer) on either side. Mk. II tools reuse the source tool model with
an enchanted glint. Item IDs: dimdoors:rift_remover_mk2 and
dimdoors:rift_stabilizer_mk2.

Only unstabilized, non-closing detached rifts contribute to chunk instability.
Their number and size increase the probability of spontaneous new rifts,
with one spawn attempt per chunk per second. Nearby unstable/unlinked
rifts may merge when at least one is devouring. Linked rifts and active
private-pocket return anchors are not merged, to avoid destroying links.
Natural rift growth runs at one fifth of the former rate (including existing saves).
The riftGrowthSpeed setting remains a multiplier; 1 is the new baseline.
Devouring rifts destroy breakable blocks without drops, feeding their growth.
Critical rifts also pull nearby non-creative, non-spectator entities.
There is no entity-consumption mechanic. Pocket dimensions are protected
from catastrophes by default. Blocks with block entities, fluids, doors,
trapdoors and unbreakable blocks are excluded; additional blocks can be
protected using the dimdoors:rift_protected block tag. No external land
claim API is integrated: test on a disposable world before using on a server.

Configuration is in the existing Dimensional Doors general config:
riftRemoverLimit, riftStabilizerLimit,
riftDevouringSize, riftCriticalSize, riftCatastrophicSize, riftMaximumSize,
riftSpawnChancePerPair, riftMaxPerChunk, riftBlockEnergy,
riftBlocksPerSecond, riftMergeRange, riftPullEntities,
riftsAffectPocketDimensions, threadRipperCooldown, unstableRiftSearchRadius, unstableRiftExpandSearch, and
enableRiftCatastrophes. Keep thresholds in ascending order.
Disable enableRiftCatastrophes to disable spreading, merging, consumption
and attraction; ordinary upstream rift growth and decay still operate.

## In-game test checklist

On a disposable world, with both server and client using this fork:

1. Check white exposed crack geometry, core and particles in daylight and darkness. Verify that door portals retain the original blue appearance, and that both swords appear separately.
2. Target a creature from its front, back, and sides. Verify normal right click always lands behind it and blocked rear landing spots cause the teleport to fail. Sneak-use while aiming at a mob, another player, a chest, a block or an exposed rift must send only the wielder into their own domain. Existing guest return links should still work after saving and restarting.
3. Retreat to a pocket; verify that the return door works and another
   player cannot enter the owner's pocket through the unstable tear.
4. Set smaller thresholds temporarily and observe block consumption,
   nearby rift formation, merger, and critical entity attraction.
5. Verify stable and closing rifts do not perform those actions.
6. Verify Thread Ripper opens exposed rifts as temporary walk-through portals and sneak-use on a rift escapes into the wielder's domain without opening or sealing the targeted rift. Test exact containment thresholds for all four containment tools, save/restart
   the world, and verify rift size and stabilized/closing state persist.
7. Verify that Mk. II upgrades craft and the old item IDs are preserved.
8. Restore the normal configuration and monitor tick times before
   installing in an existing world.

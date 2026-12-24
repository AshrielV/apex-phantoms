# Apex Phantoms

Phantoms that really fly. They glide on elytra physics, bank and roll through any attitude, dive bomb whoever they spot, and hunt down anyone who takes to the air.

![A phantom boosting through its own sonic rings](docs/boost.png)

Requires Minecraft 1.21.1 and NeoForge 21.1.150 or newer, on both the client and the server. There are no other dependencies.

It changes the vanilla phantom instead of adding a new mob, so spawning, drops, health, damage and data packs all work as before. Textures from resource packs still apply.

## Flight

- Phantoms use the elytra glide formula with less drag. Diving gains speed and climbing costs it.
- The model has no rotation limits. It rolls into turns, flips over into steep dives and pulls out of them, with wings that beat, glide, tuck and twist to match.
- **Shrieking is a boost.** It is the only time a phantom shrieks, and the only way it can gain speed in a hurry. Each shriek leaves a trail of the warden's sonic rings, facing along the flight path. The stronger the boost, the more rings.
- Flapping keeps a phantom in the air but never makes it fast.

## On the ground

1. **Scanning.** A new phantom circles above the nearest player until it can see them. On the ground it only sees 32 blocks, slightly more than its circling height of 24, so a roof keeps you hidden.
2. **The surprise.** It looks for a clear path, points at you, shrieks, and dive bombs. This happens once.
3. **Breaking away.** Hit or miss, it snaps out of the dive into a steep, banking climb, and shrieks if it needs the speed.
4. **Circling.** It looks for the next clear way in, then dives again. These dives are silent and run on gravity alone, with a shriek to get away afterwards. There are two kinds:
   - **Low pass:** drops at once, then skims along the ground straight at you.
   - **Plunge:** flies on until it is nearly overhead, then drops.

In the last few blocks of a dive it is too fast to turn with you, so sidestepping works. Damaging it breaks off the attack, and so do cats, as in vanilla.

## In the air

- Phantoms spot a gliding player from up to 128 blocks away. One that is not already after someone else turns to match your course and boosts.
- From there it flies slightly faster than you do, whatever your speed, and closes in on an interception course.
- **It answers every boost.** It does not look for rockets. It compares your speed with what gliding alone could have given you, so riptide, modded thrusters and folding your wings to drop all count.
- Within 10 blocks it boosts into a strike. A hit folds your wings, and pressing jump opens them again. Then it peels off and lines up for another one.
- You are safe from the chase once you land. You are then a player on the ground, being circled by a phantom.

## Configuration

`config/apex_phantoms-common.toml`, or the Mods screen. The server's values count.

| Option | Default | |
|---|---|---|
| `circleHeight` | 24 | Blocks above a player that phantoms circle |
| `groundSightMargin` | 8 | How much further than that they see players on the ground |
| `airSightRange` | 128 | How far they see flying players |
| `secondsBetweenAttacks` | 4 | Average time spent circling between dives |
| `groundBoostSpeed` | 30 | Blocks per second a shriek reaches around players on the ground |
| `maxGlideSpeed` | 80 | The fastest a phantom can fly, in blocks per second. An elytra with rockets reaches about 33 |
| `closingSpeed` | 3 | How much faster than a flying player they fly, in blocks per second |
| `strikeDistance` | 10 | How close they get to a flying player before the strike |

## Building

`./gradlew build` writes the jar to `build/libs`. `./gradlew runGroundTests runAirTests` checks behavior on two test servers at once and records every flight to `run/*-tests/flights`. `./gradlew runShots` flies a real client with an elytra and takes screenshots of what comes after it.

## License

MIT

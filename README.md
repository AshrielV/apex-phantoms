# Apex Phantoms

Phantoms that really fly. They glide on elytra physics, bank and roll through any attitude, dive bomb whoever they spot, and hunt down anyone who takes to the air. And hiding underground no longer helps the sleepless: that is where the phathoms are.

![A phantom boosting through its own sonic rings](docs/boost.png)

Requires Minecraft 1.21.1 and NeoForge 21.1.150 or newer, on both the client and the server. There are no other dependencies.

It changes the vanilla phantom instead of replacing it, so spawning, drops, health, damage and data packs all work as before. Textures from resource packs still apply.

## Flight

- Phantoms use the elytra glide formula with less drag. Diving gains speed and climbing costs it.
- The model has no rotation limits. It rolls into turns, flips over into steep dives and pulls out of them, with wings that beat, glide, tuck and twist to match.
- **Shrieking is a boost.** It is the only time a phantom shrieks, and the only way it can gain speed in a hurry. Each shriek leaves a trail of the warden's sonic rings, facing along the flight path. The stronger the boost, the more rings.
- Flapping keeps a phantom in the air but never makes it fast. It makes no sound, and neither does anything else a phantom does besides shrieking, biting and getting hurt.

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

## The Phathom

![A phathom on the floor, shrieking from a wall, hanging on a wall and under a ceiling](docs/phathom.png)

Phathoms stand in for phantoms when you are underground: no daylight, and at least 16 blocks below the surface. They follow vanilla's rules for phantoms: three days without sleep, at night or in a thunderstorm, with the same odds and in the same numbers, and never while `doInsomnia` is off. They have a phantom's health, damage and drops, and their damage scales with difficulty the same way. They appear in the dark, out of sight, and always in a cave that connects to where you are.

- **They leap.** Up to 26 blocks at a time, from floor to wall to ceiling, and they hang on wherever they land.
- **They stalk.** At first a phathom keeps to the walls above you and only watches, for up to 35 seconds. Look straight at it for a moment, or hit it, and the hunt is on.
- **They fight like it is a dance.** They circle just out of reach, rush in to claw at you, or crouch and pounce from a wall. A pounce goes where you were heading, so change direction.
- **They dodge.** Come too close and they flip over backwards, out of reach.
- **They shriek at you.** It uses the phantom's voice, but it is an attack: a line of sonic rings that does no damage and leaves you **Woozy**. It goes still for a moment first, and that is your cue: standing around or strolling on usually gets you hit, a sprint to the side usually saves you. Walls stop it.
- **You can block or parry it.** The shriek is a real projectile that hits for no damage. A shield stops it, and mods that parry projectiles, such as Parry It!, send it back. Either way you stay clear-headed.
- **They are quiet.** Like phantoms, they make no sound until they shriek, bite or get hurt.

**Woozy** lasts 4 to 8 seconds and gives your view the weight and drag of the cinematic camera. Your own camera setting is not touched. Milk cures it.

Cats keep phathoms from attacking, daylight burns them, and there is a spawn egg.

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
| `insomniaDimensions` | none | More dimensions where phantoms and phathoms come for the sleepless, see below |
| `phathoms` | true | Whether phathoms come for the sleepless underground |
| `phathomsOnlyAtNight` | true | Whether they wait for the night, like phantoms. Turn it off and they come at any time |
| `phathomDepth` | 16 | How many blocks below the surface you have to be |
| `mostPhathoms` | 0 | No more come while there are this many around you. 0 means no limit, like phantoms |

### Other dimensions

Vanilla sends phantoms to the overworld only, and so does this mod. To bring them to another dimension, such as one that a mod adds, name it:

```toml
insomniaDimensions = ["some_mod:some_dimension", "another_mod:*"]
```

`another_mod:*` stands for all of a mod's dimensions and `*` for every dimension there is. Phantoms come above ground and phathoms below, by the same rules as in the overworld. One of vanilla's rules can matter here: phantoms only come to players under the open sky at height 63 or above, whatever the dimension's own sea level is. Dimensions without a sky have no night to wait for, so there they come at any time. Changes count at once, without a restart.

## Building

`./gradlew build` writes the jar to `build/libs`. `./gradlew runGroundTests runAirTests runPhathomTests runRulesTests` checks behavior on four test servers at once and records every move to `run/*-tests/flights`. `./gradlew runShots` flies a real client with an elytra and takes screenshots of what comes after it. `./gradlew runPhathomPoses runPhathomHunt` does the same in a cave.

## License

MIT

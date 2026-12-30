# Verdant Deep settings

How to tune the holes, the basilisk and the curse. Words follow the [project glossary](https://github.com/mttstwrt/mc-kit-planning/blob/main/projects/verdant-deep/glossary.md). Each setting's exact meaning and limits are in the Javadoc of the record that reads it (`ravine/*Settings.java`, `DiscTheme`, `Dials`, `BasiliskTuning`).

## Where the settings are

- **Holes:** almost everything is in `common/src/main/resources/data/verdant_deep/worldgen/density_function/ravine/carve.json`. A datapack can replace it with a whole copy at the same path; it then has to keep up with the mod's changes.
- **Single plants:** what one plant is made of (a vine's length, a cap's width) is its own file under `worldgen/configured_feature/disc/`.
- **Gas:** each gas type is a file under `data/verdant_deep/volumetrics/medium/`. Where gas comes from is the `gas` block of `carve.json`.
- **Checking what is live:** the log lines `Ravine settings:`, `Roots:`, `Falls:`, `Dials:` and `Curse:` at world load show the values in use. A value outside its range fails the load with a message that names it.
- **Terrain changes apply to new chunks.** In an explored world, new ground meets old at a seam.

## Dials

For more or less of a thing without editing `carve.json`. The file is `config/verdant_deep.json` in the game's folder (in Prism, the instance's `.minecraft/config`; on a server, beside `server.properties`). The mod writes it the first time a world loads, with every dial at 1. 0 is none, 1 is as shipped, 2 is twice as much; `holes` goes from 0 to 1 and the rest from 0 to 10. It is read when a world loads. `beehives`, `spider_nests` and `shelter` can also be turned while the world runs, with `/abyss dial`.

| Dial | What it turns |
|---|---|
| `holes` | the share of holes kept. It cannot add holes: that needs a smaller `cell_size` in `carve.json` |
| `roots` | how many great and crossing roots, their branches and links. 0 removes roots |
| `falls`, `springs` | how many falls, with the short cascades inside the hole, and how many springs a hole has |
| `ruins`, `troves`, `beehives` | first more discs get them, then each disc gets more. 0 removes them. `ruins` also turns the share of alcoves with a wall ruin |
| `spider_nests` | at 1, each hole tries for two under discs and two in the wall. The number scales with the dial and depends on room. 0 removes both kinds. The small nest troves have their own dial below |
| `hoards`, `nests` | the weight of trove kinds in those groups |
| `rough_ground` | how much of a disc's top has mounds and outcrops. Terrace pools stay |
| `haze` | the chasm haze density when the world loads |
| `shelter` | how much each column of rock contributes to chasm haze. Lower it to clear the air with a smaller breach. At 0 the chasm haze disappears. Disc mist is independent |
| `sun` | how far out from under the hole's mouth sun-fed growth reaches. On a surface shelf sun-fed growth (its trees) grows wherever the sky is open over the ground instead |
| `growth.lights`, `growth.giants`, `growth.rim` | how often the plants in the tag `#verdant_deep:dial/<name>` grow |
| `themes.<biome id>` | that theme's weight |
| `region_size` | average discs per region, at least one. Larger values give fewer regions |
| `region_reach` | how far a region reaches up and down compared with sideways. At 0, even a small height difference counts heavily |
| `region_strength` | how often a disc uses its region's preference, capped at 100%. At 0 the original independent draws return |
| `region_contrast` | how often a disc that uses a region's preference turns it round, capped at 100% |
| `region_links` | target share in the largest group of linked discs per region (half by default). 0 stops new rock links. Existing roots remain |

A dial at 0 removes entries from a growth list, which moves the plants listed after them. Any other value moves nothing else. A dial value that breaks a rule is logged, and the world loads with every dial at 1. Not on a dial: the rim's height, layer spacing, the wall's unevenness and large shapes, root thickness and wide falls.

## Live commands (operators)

| Command | Does |
|---|---|
| `/abyss stats` | what the hole you are in holds |
| `/abyss audit <x1> <z1> <x2> <z2>` | writes what generation planned for the discs in those chunks, with a local `region` number per disc, spider nests (position, pool and rotation), the holes' wild beehives (theme, position and loot table), the blocks of the hole's roots, a list of each hole's falls and the layers they start and land on, the large shapes in its wall (centre, width, height, depth and floor), the ruins in its alcoves (kind, pieces, how many discs across the hole have a clear line to it and the nearest such place), the biome, temperature and precipitation outside each few blocks of its rim with what may hang there (`rim`) and the boxes of its city's pieces, to `verdant_deep_audit/` beside the server's files, to compare with a saved world. Loads no chunks |
| `/abyss dial` | shows the live dials. Use `/abyss dial shelter <value>` to change haze in loaded holes. Use `/abyss dial spider_nests <value>` or `/abyss dial beehives <value>` for new chunks. Spider nests keep clear of hives, so changing hives can move a planned spider nest. The game settles what stands in a chunk while it is up to 8 chunks beyond the finished land, so structures that near to explored land may already be settled |
| `/abyss dial save`, `reload`, `reset` | saves all live dials to `config/verdant_deep.json` and leaves the rest of the file as it is, reads them from there again, or resets them to 1 without touching the file |
| `/abyss basilisk` | lists the basilisk values; `<name>` explains one, `<name> <value>` sets it for every basilisk at once |
| `/abyss basilisk save`, `reload`, `reset` | writes the values to `config/verdant_deep_basilisk.json`, reads the file again, or goes back to the shipped values without touching the file |
| `/volumetrics tune medium verdant_deep:<gas type> <setting> <value>` | tunes a gas type live. Copy the result into its file under `volumetrics/medium/` |

## Disc regions

Each disc belongs to the nearest numbered region in its hole. Near the boundary it can follow the neighbouring region instead. A disc can also turn its region's preference round and contrast with it. If most of the eligible weight belongs to one family, that family can still win. The region number stays the same either way.

The forest family covers jungle, birch and spruce. Water covers mangrove, cherry and lake. Lush is the garden family. Crystal, lava and badlands each form their own family. Themes without a `family` share one group. Each region ranks the families at random. A disc weighs that ranking by its own placement limits and weights to pick a family, then picks a theme within it, so a theme is as common over many holes as its weight makes it. A lake that cannot feed a fall draws again without lake.

## Chasm haze

A narrow tunnel has little effect. Each quarter of the chasm, in each of two height bands below the bowl, is compared with the rock it had when the server first saw it. With 60% or more of that rock left the haze is full, and at 20% it is gone. Open a side of the chasm and the haze draws back from there first. Openings on opposite sides leave a narrow column in the middle, and it goes with the last of the rock. The server samples rock every four blocks. Five solid samples three blocks apart up a column count towards it. A single roof or pillar is too little. Rebuilding thick walls inside the old outline brings haze back.

Unvisited terrain counts as intact. After visiting a chunk the server keeps its first and last readings with the world, including when that chunk unloads. In a world explored before this version, the first reading is the terrain as it stands on the next visit, so earlier digging counts as natural. An edit that bypasses ordinary Minecraft block updates appears on the next chunk load. The survey is approximate and does not keep enclosed rooms clear.

## Jungle steam

The ground and water of jungle discs, which only grow inside the hole, give off `verdant_deep:steam`. It rises at 2 blocks per second and turns into `verdant_deep:mist` at `converts.0.rate`, 2.0 by default. On a seed-11 disc, steam was about half of the plume at the ground, a sixth of it 8 blocks up and gone 16 blocks up. It turns more slowly near the ground, where the air is already full of mist. The transition follows each disc's ground because it depends on time, not on a world height as the library's `above` setting would.

For a taller column of steam, try `/volumetrics tune medium verdant_deep:steam converts.0.rate 1.2`. At 0.55 steam never fully turned into mist. Use `/volumetrics tune medium verdant_deep:steam save` to keep the change or `/volumetrics tune medium verdant_deep:steam reset` to restore the defaults.

## Mist sources

Look for splashes over a shallow pool, usually near the middle of a disc. Cover the water, drain it or replace the moss block underneath. When the last open pool on the disc closes, its bank fades and the edge stops spilling. Steam and mist already in the air take longer to drift away. Uncover the water or put the pool back to restore the bank.

A water block over a moss block with air immediately above works on any disc, including a surface shelf or lava disc. Water can be one block below the original top block, level with it or up to two blocks higher. Flowing water counts. Waterlogged blocks do not. Several pools on the same disc share a bank. Only loaded pools feed it. A pool in the shaft or outside the disc has no effect.

New underground discs that previously had a bank try to generate a pool near their middle, clear of ruins and falls. Some have no suitable spot. Existing chunks get no new blocks. You can make a pool there yourself.

## Mist over the disc edge

A disc whose mist was drawn dense also spills it over its disc edge, in up to `most` fingers about `spacing` blocks apart. The first stand on the side that faces the middle of the hole. These and the size of each finger are in `gas.disc_fog.spill` of `carve.json`. Without that block the mist stays on the disc. A finger needs open air below the edge. Roots and leaves can hold one back, so a disc with fewer than three clear places also uses its next best ones. A disc closed in by the wall on every side has nowhere to spill and gets ordinary mist instead of dense mist.

How the mist falls and how thick it looks is the gas type `verdant_deep:spilling_mist`. Try `/volumetrics tune medium verdant_deep:spilling_mist optics.extinction 0.5` for thinner falls (1.0 as shipped), and `motion.decay` for how soon they thin out: lower reaches further down. The server's debug log lists each hole's dense banks with their spills.

## The basilisk

Values in `config/verdant_deep_basilisk.json`, written when a server first starts. Times are in seconds. Combat distances are for the smallest basilisk; bigger ones multiply them by their reach, up to 1.25.

| Name | Ships | Range | What it is |
|---|---|---|---|
| `spawn_chance_rim`, `spawn_chance_floor` | 0.15, 0.6 | 0 to 1 | chance a spawn attempt is kept just under the rim and at the hole floor, eased between them by depth |
| `spawn_below_rim` | 3 | 0 to 64 | blocks under the rim where spawning begins |
| `spawn_spacing` | 32 | 0 to 128 | blocks round a spawn that must hold no other basilisk |
| `spawn_asleep` | 0.3 | 0 to 1 | chance a natural spawn starts asleep |
| `variant_main_share` | 0.7 | 0 to 1 | share of basilisks above the hole's lowest layer that take their disc theme's main look; the rest take one of the other two at even odds |
| `patrol_radius` | 28 | 4 to 96 | radius round its den for patrols and picking a target |
| `patrol_leg` | 16 | 4 to 48 | longest walk between two stops |
| `patrol_pause_min`, `patrol_pause_max` | 2, 6 | 0 to 60 | pause at each stop |
| `patrol_speed` | 0.6 | 0.1 to 2 | patrol speed, times its walking speed |
| `awake_min`, `awake_max` | 180, 360 | 10 to 3600 | time awake and not fighting before it goes back to rest |
| `rest_min`, `rest_max` | 60, 150 | 5 to 3600 | how long it rests before waking by itself |
| `circle_min`, `circle_max` | 6, 16 | 2 to 48 | nearest and farthest it circles its target between strikes |
| `circle_speed` | 1 | 0.2 to 3 | circling speed, times its fighting speed |
| `trail_spacing` | 5 | 1 to 32 | average distance between slither marks |
| `trail_lifetime` | 8 | 0 to 60 | how long a mark lasts; 0 turns the trail off |
| `search_patience` | 10 | 1 to 60 | time to find an approach once it can lunge |
| `hunt_rest` | 12 | 0 to 120 | quiet time after a hunt before it picks another passer-by |
| `first_lunge_delay` | 4 | 0 to 60 | shortest time from finding a target to the first lunge |
| `strike_interval_min`, `strike_interval_max` | 4, 12 | 0.5 to 60 | time between strikes |
| `bite_cooldown` | 3 | 0.5 to 30 | shortest time between snaps at a target that comes too close |
| `lunge_hold` | 0.3 | 0 to 2 | how long it holds its raised or coiled pose before a lunge's dash. The aim locks 0.15 s before the dash |
| `lunge_foliage` | 4 | 0 to 16 | blocks of leaves a lunge may break through, measured along its path; 0 keeps lunges out of leaves |
| `retreat_distance` | 7 | 2 to 32 | how far it backs off after a strike |
| `retreat_time` | 3 | 0.5 to 20 | longest a retreat lasts |
| `retreat_speed` | 1.35 | 0.2 to 3 | retreat speed, times its fighting speed |
| `cover` | 0.6 | 0 to 1 | how strongly it prefers spots its target cannot see |

A lunge strikes from the wind-up: the body dashes along the ground while the head comes down from where the pose held it onto the target. It goes through blocks in the `verdant_deep:basilisk_foliage` block tag (leaves) and breaks the ones its body and head touch, where `mobGriefing` allows and, on NeoForge, no protection mod objects. The dash follows the ground: it steps up onto anything up to a block high, such as an incline or amethyst on the floor, and down onto lower ground. It stops before anything taller, any other block in its way, and a drop or lava. Where the raised head would meet a block on its way down, it coils low instead. Walking basilisks chew through the same blocks on the same terms.

Basilisks spawn in a hole's open air on discs whose biome lists them, from `spawn_below_rim` down to the hole floor, and only where the whole body fits coiled. They have their own mob category, `verdant_deep:roaming_boss`: at most 3 round a player, so monsters never crowd them out.

Each basilisk takes one of four looks where it first appears and keeps it when it roams. In the city's cavern and on the hole's lowest layer of discs it is the lantern, which glows. Above that, a disc theme's main look takes `variant_main_share` of them: the cobra on jungle and lush discs (and anywhere else), the viper on mangrove discs and the crowned on lava and crystal discs. The rest take one of the other two. `/summon verdant_deep:basilisk ~ ~ ~ {Variant:"lantern"}` picks one: `cobra`, `crowned`, `lantern` or `viper`.

## The curse of descent

The `curse` block of `carve.json`. Each player inside a hole has a depth they are used to, which follows their real height at a set rate. When the gap grows, they get wither, a level per step. Climbing down a ladder never opens a gap; a drop, an ender pearl or a knock does, and waiting closes it. Without the block there is no curse. Creative and spectator players are exempt. Milk clears it, like any wither.

| Setting | Meaning |
|---|---|
| `rate_down`, `rate_up` | blocks per tick the used-to depth follows a player (0.12 is about a ladder's speed) |
| `levels` | the gaps at which wither I, II and so on begin. Layers are 20 apart, so a first gap just over 20 makes one drop between discs free |
| `duration` | ticks each dose of wither lasts |
| `margin` | blocks outside the hole's open air that still count as inside |
| `depth_strictness` | 0 to 0.9: how much the gaps shrink towards the hole floor |

## What each block of `carve.json` holds

| Block | Holds |
|---|---|
| `cell_size`, `chance`, `salt`, `size_bias` | where holes can be: one try per cell of `cell_size` blocks |
| `floor`, `top`, `cavern_radius`, `cavern_height` | the hole floor's height, the highest a hole may reach, and the city cavern |
| `cone` | the cone's radii, the central shaft's width, layer spacing, how often discs stack or carry riders. `cone.rim`: how deep the rim sits under the ground and how much ground a hole needs round its mouth. `cone.rim.collar`: the entrance bowl and its surface shelves |
| `wall_noise` | how uneven the wall is, as three layers of noise |
| `rock_bands` | stone across the wall of the cone and of the disc domes cut into it. Each `depth` runs from 0 at the rim where the entrance bowl meets the cone to 1 at the hole floor. The middle row rises or dips by one block. `half_height` adds rows on either side. The defaults are seven rows of calcite at 16%, granite at 50% and sandstone at 82%. Set `stone` to a solid block state. Rock where a wall spring may open keeps its own stone. Remove the list for plain walls. Changes apply to new chunks |
| `wall_shapes` | the large shapes in a cone's wall: `alcoves`, `shelves`, `ribs` and `overhangs`, each with the most a hole has (`count`), its size round the wall (`across`) and up it (`height`), and how far it moves the wall (`depth`). `clearance` is the room kept round them. They fill the wall that discs, roots, falls, buildings and large caves leave whole, so a crowded hole has fewer. Without the block the wall has none |
| `wall_ruins` | the ruins built into alcoves: a shrine, a doorway or a collapsed room. `share` is the share of a hole's alcoves that hold one, rounded down, and `least` the fewest a hole is to have. An alcove is passed over if it is too small, turned more than 33 degrees from the block grid, or has no clear line to a disc 30 to 95 blocks away, so a hole may have fewer. Nothing of a ruin stands out past the wall's face or nearer to a root, fall, disc or building than the alcove itself, which keeps `wall_shapes.clearance` blocks (at least 4). So the 3 blocks over a walkable root stay open, as they do over bridges and ledges. Without the block no alcove has a ruin. Changes apply to new chunks |
| `entrance_shapes` | the shapes in the slope of the entrance bowl: `outcrops` stand out of it, `slumps` lie under it and `steps` drop at once with nearly level ground above and below. Each has the most a hole has (`count`), its size along the slope (`across`) and up it (`along`), and how far it stands out, sinks or drops (`height`). `clearance` is the room kept to shelves, other discs, roots and falls. They fill the slope that those leave open, so a bowl full of shelves has fewer, and they move nothing else. Needs a `cone.rim.collar.depth` above 0. Without the block the slope is even |
| `hanging_plants` | the plants that hang from the rim and the wall below it, in curtains with bare wall between them. `stretch` is the blocks of rim to each curtain and `cover` the share of it that curtains take at most, so 0.5 leaves at least half bare. `reach` is how far below the rim the lowest may hang and `headroom` the air kept under each. What hangs goes by the biome of the ground just outside that part of the rim: `harsh` where it is colder than 0.3 or has no rain or snow, which takes only `hanging_roots` and `lichen`, then the first entry of `near` whose biome tag holds it, then `otherwise`. In each, `density` is how full a curtain is, and each plant has a `weight` and a `length` in blocks. They hang from the wall and from the undersides of surface shelves, not from other discs or roots, whose own plants come from their themes. Under `harsh` ground the vines and glow berries that other features hang from the same rock are taken down where they hang into the hole, except inside a disc's dome. Without the block nothing is added. Changes apply to new chunks. A vine goes on growing down where players are, as any vine does (gamerule `doVinesSpread`) |
| `discs` | disc sizes, platform thickness, stem thickness and how much a platform dishes |
| `regions` | `size` (15 discs per region), `reach` (0.55 vertical blocks per horizontal block), `strength` (0.96) and `contrast` (0.125). Without this section discs draw independently and the audit reports region 0 |
| `disc_themes` | one entry per theme with its `family`, biome and the vanilla biome it `inherits`, `weight` and where it may appear (`only`, `by_height`, `by_size`, `by_distance`), `palette`, `water`, `growth`, `ground`, `wildness`, `ruins`, `troves`, `beehives` (lush, jungle and birch) and `gas` |
| `roots` | how many great and crossing roots, how thick, how they wind, and their wood |
| `falls` | how many falls (at most: each needs a lower disc to land on, with its way down clear of roots, ruins and the city), their width, the smallest drop, plunge pools, how far a cascade runs (`chain`, `max_steps`), wide falls (`curtain`), springs, and the short cascades added between the surface discs and the lowest layer (`short_cascades`: how many, how wide, and the chance that one has a second fall). Water from higher up never lands on the lowest layer of discs |
| `wall_bowls` | what happens to the terrain's water and lava where the wall cuts into it |
| `gas` | the haze, spray at the falls, mist at springs and over discs, how dense disc mist rolls over the disc edge (`disc_fog.spill`), cavern mist, and how gas drifts towards the middle |
| `sun` | how far sun-fed growth reaches from under the mouth; a surface shelf's sun is the open sky |
| `environment` | biomes no hole opens in, and the cavern's biome |
| `curse` | see above |

A `ravine` block in place of `cone` still gives the old long ravine, which is no longer the default.

## If you see this, turn that

| In game | Turn | Which way |
|---|---|---|
| Trees end in a wall at the disc edge | the trees' `rim_fade` | `to` towards 0, `width` and `reach` up |
| Too little hangs over the disc edge | `every` of `rim_bush*`, `rim_tree` | down |
| The disc edge is so overgrown its layers are hidden | `every` of `rim_vines`, `rim_leaves`, `rim_roots` | up |
| A disc is too thick to walk through | the theme's `wildness.max` | down to 1 or less |
| Every disc of a theme looks alike | `wildness` | `min` and `max` further apart |
| Mist falling off the discs hides too much, or is hardly there | `rate` and `most` of `gas.disc_fog.spill` | down for less, up for more. See [Mist over the disc edge](#mist-over-the-disc-edge) |
| Too few spider nests | `spider_nests` | raise it for more. Look for webbed landings under discs or in the wall. Use `/locate structure verdant_deep:spider_nests` to find a nearby nest |
| Wild beehives are never met, or everywhere | the `beehives` dial; for one theme, `beehives.chance` and `every` | chance up, or `every` down, for more. Hives stand last, in the room that ruins, troves and falls leave. Jungle discs leave little, so its chance is already 1, and a higher dial gives each disc more hives to try for. `/locate structure verdant_deep:disc_beehives` finds one |
| Giants are never met, or everywhere | `every` of `giant_*` and `glow_bulb*` | down for more, up for fewer |
| A disc is too dark, or too lit for monsters | `every` of the lights | up for darker, down for lighter |
| The wall looks bare, or too broken up | `count` of `wall_shapes.shelves`, `ribs`, `overhangs`, `alcoves` | up for more, down for fewer |
| Too few or too many ruins in the wall | `wall_ruins.share`, then `least` | up for more. `/locate structure verdant_deep:wall_ruins` finds one |
| The wall under the rim looks bare, or the plants shut out the sky | `hanging_plants.cover`, then `density` | up for more, down for wider gaps |
| Curtains under the rim are too long or too short | `length` of the plants in `hanging_plants`; `reach` for the lowest | up for longer |
| The entrance slope looks too even, or too broken up | `count` and `height` of `entrance_shapes.outcrops`, `slumps`, `steps` | up for more, down for fewer or flatter |
| The ground looks flat | `ground.mounds` | `size` first, then `height` and `cover` |
| Outcrops are in the way | `ground.outcrops.cover` | down, or remove `outcrops` |
| Too many or too few falls | `falls.count`, `falls.min_drop` | the range; a smaller drop lets more places have one |
| Cascades run on too far | `falls.chain`, `falls.max_steps` | down |
| Wide falls too common, or never seen | `falls.curtain.chance`, `min_radius` | chance down or up; a smaller radius lets smaller discs have one |
| A theme never starts a fall | its `water` | it needs a pond or stream that reaches the bank. Lush and crystal have no water, and lava ponds start no falls |
| Springs go unnoticed | `falls.springs.count` | up |

Each entry of a theme's `growth` draws its own places. Lowering an `every` or raising `wildness` keeps that entry's plants and adds more between them. Adding, removing or reordering an entry moves the plants of every entry after it.

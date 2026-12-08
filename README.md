# Shattered Islands (NeoForge 1.21.1)

## Build
Needs JDK 21 and an internet connection.

    ./gradlew build        (Windows: gradlew.bat build)

The jar appears in `build/libs/`. For a test game: `./gradlew runClient`.

Test runs also load the mods in `testmods/` (copied into `run/mods` first, by the `copyTestMods`
task in `build.gradle`): Create 6.0.10, Sable 2.0.5, Create Aeronautics 1.3.2 (bundled, with
Simulated and Offroad) and Create Cosmonautics 26.08.307 (which has Dimensional Sable 1.0.5 built
in, so test runs use Shattered Islands' own ship transfer). Dimensional Sable 1.1.0 is in `libs/`, only for
compiling: it cannot be loaded together with Cosmonautics. To test ships with it, copy it into
`testmods/` and remove the Cosmonautics jar from `testmods/` and `run/mods`. Create brings Flywheel and Ponder, Sable brings Veil. To test with other
versions or without one of them, change the jars in `testmods/` and delete the old one from
`run/mods`. The jars (also those in `libs/`) are not in git (`.gitignore`); they are not part of the built mod.

The test server (`./gradlew runServer`) runs in its own folder, `run-server/`, without those mods: only
Shattered Islands, so any client with just Shattered Islands can join it (`localhost`; `online-mode=false`
in `run-server/server.properties`, for the dev client's offline name). `./gradlew runCleanClient` starts
such a client (its own folder, `run-clean/`, no test mods); a game with just the built jar from
`build/libs/` in its `mods` folder joins it as well.

## What it does
- Separate dimension `shatteredislands:shattered_islands`. The overworld is unchanged.
- Mod icon in the mod list: a floating island in front of a rift (`shatteredislands_logo.png`,
  drawn by `tools/make_mod_icon.py`).
- In the middle: a central island about 200 blocks across with an irregular outline, its rim at
  y=120, a round hole 40 blocks across through its centre, and fragments floating around it.
- A rift hangs in the hole at y=70: four overlapping panes of glass through the same centre,
  each turned a different way and shattered in 3D. The biggest is about 30 blocks tall and 13 wide,
  the others 85%, 70% and 55% of that. Each breaks along radial cracks and 4 rings around the
  centre, so pieces are small in the middle and much bigger outside. Each shard flies apart from
  the pane, outwards and out of it, and is turned at a random angle, more so farther out; it
  drifts very slightly and has glowing edges. The glass is a window into far-away starry space:
  what shows through it depends on where you look from, so the stars stay put as you move rather
  than sticking to the shards (`textures/environment/rift_space.png`). 14 glowing cracks branch
  out from the centre in every direction, 22-47 blocks long, with light running outwards along
  them. Close by (64 blocks), particles are drawn into it, it drones with a low hum, and it crackles and sparks now and then. It has
  no collision; touching its centre takes you to the overworld (see "Travelling through rifts"). Panes (angles, sizes) and how far shards fly apart (`SPREAD`):
  top of `client/rift/RiftShape.java`; position, pattern seed, distances: `client/rift/CentralRift.java`.
- Then an empty ring: no other island comes within 300 blocks of 0,0.
- Beyond that, one island per 352-block grid cell, placed at random within its cell:
  - Normal islands: radius 28-50, base height anywhere from y=70 to y=250.
  - Giant islands (30%): radius 70-100, base height y=100-210, with 3-8 small broken-off
    fragments floating around them up to 25 blocks higher or lower. Only giants and the
    central island have fragments.
  - Islands are at least 40 blocks apart.
- Three biomes in irregular patches about 56 blocks across, so a normal island usually has
  a few biomes and a giant one many. Shattered Plains is the most common (50%), the two forests 25% each.
  - Shattered Plains: no trees, mostly warped grass.
  - Shattered Oak Forest: shattered oaks with some shattered birches, short grass. The patch at spawn is always this.
  - Shattered Spruce Forest: shattered spruces with some shattered birches, short grass with a little warped grass, wolves.
- No flowers anywhere.
- The islands are made of vanilla blocks: grass blocks over dirt over stone, with patches of andesite
  and scattered cobblestone; vanilla logs, leaves and short grass. Only where they are cracked (see
  Cracked blocks) are the rock and soil blocks of the mod's own, which look and drop like the vanilla ones.
- Big islands (giants and the central island) are joined to every small fragment floating around
  them: by a walkable bridge 5 wide when the two are close in height, either sunstone bricks with a
  parapet or oak, spruce or birch planks with fences, posts and a log beam, climbing with
  stairs and lit by lanterns at both ends; where no bridge fits (too far, too steep, land in the way)
  by magic: a swaying stream of golden light and
  sparks hanging between the bottoms of the two, under their centres, coming straight out of the stone
  (drawn by the game, not blocks; where it leaves the rock is kept as coordinates, worked out from the
  world generator and sent to nearby players, so no block marks it and no hole is left: `world/MagicLinks.java`,
  `client/world/MagicLinksClient.java`, `MagicStream`. A stream is not drawn once the rock at either end is
  mined away. The invisible anchor blocks older worlds have turn back into stone when loaded,
  `MagicAnchorBlock`). The sunstone focus is a craftable light. Separate islands are never joined, and nothing is built through other land (`world/Bridges.java`;
  limits and chance at the top).
- Every island except the central one has relief: mountains up to about 30 blocks high and lowlands a
  few blocks deep, from smooth noise, more or less rugged per island and fading out towards the edges
  (`MOUNTAIN_HEIGHT`, `LOWLAND_DEPTH` and the other relief constants in `world/IslandLayout.java`).
- Ponds appear in every biome, 6-24 blocks across, only where land surrounds them on all sides; on a
  gentle slope the water settles at the low side and the high side becomes a bank. A pond next to
  ground rising at least 4 blocks gets a waterfall: a small pond up on the rise spills over its edge
  into the pond below (`world/ShatteredPondFeature.java`).
- A pond on an island's edge ends there, walled in with stone like the rest; no water pours off
  the islands. Should water or lava ever fall off one (a bucket, say), it stops after 24 blocks of fall,
  always above the fog (y=52), fading into mist (`MAX_FALL`, `VANISH_Y` in `world/FogFloor.java`,
  `mixin/FlowingFluidMixin.java`, `mixin/WaterFluidMixin.java`).
- Trees do not grow right against a wall of higher ground (an island's side, a cliff or a very steep
  slope), so their leaves never hang down a cliff face (the last filter in
  `placed_feature/shattered_{oak,birch,spruce}_checked.json`).
- Trees are odd shapes of vanilla logs and leaves: bent shattered oaks, forked shattered birches with
  hanging leaves, and shattered spruces that split into several cones.
- One plant of the islands' own: Shattered Warped Grass, short grass in the colours of warped roots
  (its texture made from both by `tools/make_cracked_blocks.py`). It needs shears to collect.
- No vanilla cloud layer. Instead, clouds are generated with the world: clusters of flattened
  puffs, 6-40 blocks in radius, with random shapes. Most float around y=160, the height where
  most islands are; the rest anywhere from y=140 to y=320. Every island also has a few small
  clouds clinging to its underside. No clouds anywhere near the central island: none within 16
  blocks of its farthest fragment, about 170 blocks from 0,0 (`CENTRAL_CLOUD_MARGIN` in
  `world/IslandChunkGenerator.java`). The bigger a cloud (the more blocks it is made of), the
  thicker it looks: four densities from very see-through to nearly solid white. Within a cloud
  the density also shifts a step up or down in soft patches. Cloud blocks have no
  collision: you fall through them, but slowly (at most 0.1 blocks per tick), and your fall
  distance resets inside, so a cloud breaks a fall. Mobs cannot spawn on clouds. Clouds can be
  mined by hand and placed (placed clouds are the second-thinnest density).
- With Sable installed, clouds also hold up Sable physics structures that settle on them gently.
  Sable only reports how fast something hit a block, not how heavy it is, so impact speed stands
  in for downward force: a structure touching down at 2.5 blocks per second or slower is held,
  a harder landing passes through (`MAX_SUPPORTED_IMPACT` in `compat/SableCloudBlock.java`).
- Shattered Pig, Shattered Cow and Shattered Sheep (`shatteredislands:shattered_pig`, `shattered_cow`,
  `shattered_sheep`) replace vanilla pigs, cows and sheep in the shattered biomes. They have their own
  textures and wear metal skeleton wings (gold joints, steel bones, four clawed finger struts) that fold
  along the back and spread and flap when they fall: they glide down gently and never take fall
  damage. Their babies are shattered animals too. They have spawn eggs (`client/wings/MetalWings.java`,
  `WingLayers.java`, `ShatteredAnimalRenderers.java`).
- Only these three spawn naturally on the islands: no other animals, no monsters, no bats, and
  nothing other mods add. Spawn eggs, spawners and commands still work for any mob.
- Ruins, none of them lived in (`landmarks/Ruins.java`; chances at the top), each planned once per island like the
  bridges:
  - houses after the plains villagers', small or long, alone or 2 to 4 together as a hamlet, oak, birch
    or (in spruce forests) spruce; each either worn down like a zombie village (mossy footing,
    cobwebs, broken windows, rotten planks, the door fallen out) or destroyed (walls fallen in, the roof
    mostly gone, rubble around), with a chest or barrel of village loot;
  - shelters dug into the side of an island's mountain (peak 12+ blocks above the rim), under at least
    5 blocks of rock: a stone-walled room, plank roof on spruce beams, a log frame at its mouth, an old
    campfire, a barrel and a crafting table; a 3-wide path of trodden earth and gravel (stairs on steep
    steps) leads down from it to the lowland;
  - a stretch of castle wall, crenellated, with arrow slits and a tower stub (a chest inside), broken
    off at one end with rubble below.
  Set `-Dshatteredislands.debugRuins=true` to have each one logged where it is planned.
  Ponds are never dug where a ruin stands, above or below it: the ruins always win.
- Four landmarks, each only once per world (`landmarks/Landmarks.java`):
  - the rift pillars on the central island, close round the hole (26–31 blocks from the centre, further
    where the hole's edge comes further), all different sizes (2–4 thick, 16–34 high; deepslate,
    blackstone head and foot, a chiseled sunstone band). They held the sword over the hole on great
    chains until it fell and cut the rift. Each is whole, weathered (chipped, cracked, rubble at its
    foot) or broken (its top lying beside it, its chain fallen and lying on the ground); at least one
    is broken, at most two. The chains of the standing ones hang slack down the pillar's face from
    under the head, ending in a broken link (`broken_big_chain`); long ones reach the foot and lie
    on the ground. A skeleton (`corpse`, drawn with the vanilla skeleton's model) sits against the side of a standing
    one, the fourth
    book on his knees under his hands. Use him to take it: he falls apart into a heap of bones,
    which stays;
  - a broken wizard tower: round, its top lying beside it on the ground (broken open at one end, the
    pointed roof still on the other); floors of bookshelves (the chiseled ones face in, with a few
    books in them), an enchanting table. What a stronghold library chest would hold lies about the
    floors by the shelves instead: books and enchanted books (leaning on the shelves or lying at
    their feet), paper, and the Eye armor trim leaning on a shelf somewhere. The Mage's Notes lie
    by the lectern where they fell off it, face down, half on the floor and half on its foot, their
    cover torn; books, quills, ink and amethyst lie about upstairs;
  - a sunstone storehouse: heaps and stacks of sunstone, barrels full of it, a solarium ore in a heap;
    raw solarium on the floor, a pickaxe against the wall, torches and bread on the barrels, a rail
    track out the door; no ingots anywhere. The Miner's Notebook is in the back corner under a cobweb:
    use it once to pull the web aside, again to take the book; the web is gone half a minute later;
  - a laboratory: an old, crowded two-storey workshop (stone below, timber-framed above, a flat roof
    with a railing), furnaces, cauldrons, shelves and barrels all along the walls, a bench down the
    middle. Something burst at one end of the bench: the room is scorched black round it, the floor
    and roof above fell in, the end wall is blown out (the ground is untouched). Glassware and redstone
    on the bench, the Research Log and papers on the desk upstairs, a clock on the wall. On the roof
    the observatory dome, half fallen in, with a telescope; a spyglass, a compass and papers lie about under it.
  None of them has a chest of their own things any more: what was left lies about where it was left
  (`PropBlock`: lying, leaning on a wall, hanging on one or standing; use it to take it).
  The `telescope` is a block of its own (craftable: copper, a spyglass, sticks): press use on it
  and hold, and it follows where you look until you let go, even when you look away from it.
  Great chains (`big_chain`) are crafted from a vanilla chain with four iron ingots round it (the
  broken one, `broken_big_chain`, with three). They join each other, placed or generated: along any axis, round corners
  and at branches (a heavy ring where they turn), and hook into a solid block at a loose end or
  round a corner into a wall they hang from. `broken_big_chain` is a link snapped through: it joins
  the same, except on its broken side (away from what it is placed on), where nothing joins it.
  The last three stand on islands of radius 30+, about 120° apart and 7–9 cells (2450–3150 blocks)
  from the centre, never closer than 6 cells (about 2100 blocks) to each other or to the pillars.
  Reaching each of the four earns an advancement. Those islands get no other ruins but a shelter.
  `/shatteredislands landmarks` (operators) tells where they are.
- A Nether portal built here gets its own Nether portal (X shifted by +100000), and that
  one leads back to it. If either side is broken, it is rebuilt on the next trip.
  Overworld portals behave as in vanilla.
- Days last twice as long as in the overworld (40 minutes) and nights half as long (5 minutes): one
  Shattered Islands day is 30000 ticks of the shared clock instead of 24000, so its sunrise drifts
  against the overworld's (`world/ShatteredTime.java`). Sun, moon, sky light and mob spawning all follow it.
- Beds set spawn and skip night and rain, waking you at the Shattered Islands' morning. Dying
  without a bed returns you to the overworld.
- Fog under the islands hides the void: from y=48 down to y=0 it gets steadily thicker, and nothing
  shows through at the bottom. It is blown along by the wind: banks and wisps
  stretched out in the wind's direction drift past in gusts, upper layers faster than lower ones
  (`WIND_SPEED`, `WIND_ANGLE`, `WISPS` in `client/world/VoidFog.java`). It takes
  the colour of the distance fog, so it follows the time of day. Going down into it, the distance fog
  closes in too, to 24 blocks at the bottom. Around the central island there is none, so the rift sky
  below shows: it is gone within 160 blocks of the rift (horizontally) and fades in over the next 120.
  Constants at the top of `client/world/VoidFog.java`.
- The bottom of the fog (y=0) catches players: anyone who falls that far is put back on the central
  island, without fall damage, instead of dying in the void (`world/FogFloor.java`). The screen darkens on
  the way down, stays black a few seconds while a message says a strange force returned them to where
  all roads begin, then fades back in (`client/world/FogReturnOverlay.java`).
- An ender pearl is not lost off the islands: once it flies more than 10 blocks out from the end of the
  islands (no land within 10 blocks, measured flat, at any height) it is caught in the air, and one dropped
  closer still is caught at the bottom of the fog. Its thrower is put on top of the land closest to where it
  was caught (5 damage, as a pearl always costs), with a rift message like the elytra one
  (`REACH` in `world/StrayPearls.java`).
- Mobs do not walk off the islands: a mob about to step over a drop deeper than 4 blocks stops and
  picks another way (`world/MobEdges.java`). Knocked-back mobs and ridden ones can still go over.
- When a rift opens, a giant sword (10 blocks tall, a Solarium Sword blown up) falls out of it. It
  smashes leaves, logs and plants on the way, passes through water, and where its tip meets solid
  ground it blasts a crater about 14 blocks across, hurting and throwing back anything near, and
  shatters: it leaves a heap of solarium ore and sunstone in the middle, and more of both lines the
  crater (`entity/RiftSword.java`; look: `client/rift/RiftSwordRenderer.java`). Over the middle of the
  crater, 2.5 blocks above the ground, hangs the Torn Note, still, never despawning until taken.
- While a rift event runs, players within 100 blocks of it (flat), on or near the ground under open
  sky, have their eyes drawn slowly up to the rift once its cracks spread (zooming in, the HUD fading
  out), and are held still; when it
  breaks, their eyes follow the falling sword down until it shatters (those within 16 blocks of where
  it lands may still move). From the start of the event until then, hostile mobs within 150 blocks
  vanish and none spawn (`rift/RiftSpectacle.java`, `client/rift/RiftCamera.java`).
- Advancements, in two trees (two tabs) (`data/shatteredislands/advancement/`):
  - The rift: starts with the first rift opening (`rift_opened`, for the whole server); under it
    entering the dimension, then finding solarium (raw solarium or its ore) and, as a challenge,
    visiting all four of its biomes.
  - The note: starts with reading the Torn Note (`note_read`, per player: kept open three seconds
    while held). Under it the four books, and under each what it teaches. The note is a single
    sheet, the plea that came in the sword's handle, with a hole where the people's name was;
    once it can be read it can be turned over, to a line from the mage who cast the spell on it.
  - In both, an advancement can only be earned once the one above it is
    (`mixin/PlayerAdvancementsMixin.java`); server-wide ones reach a player once their tree gets there.
- Solarium Wings, worn in the chest slot (or a Curios back / Accessories cape slot): flight as in
  creative mode while they hold charge (30 s, +20 s per level of the Soaring enchantment, up to III);
  flying drains it, standing on the ground refills it at half that pace, 7 s after the last flight; a bar beside the hotbar shows it, and the wings show on the wearer's back. In creative or
  spectator mode they do nothing, and taking them off never takes away that mode's own flight (`wings/Wings.java`,
  `client/wings/WingsHud.java`). Their recipe is learned from the third page of the first Shattered Chronicle
  (read it for a few seconds, holding the book): it shows the frame, but its two parts, the Solarium
  Strut and the Sunheart, only as "?" until made; the page before hints at them. Until learned, the
  wings cannot be crafted, and they and both parts (and their recipes) stay out of JEI, EMI and the
  creative tab until discovered (`lore/Discovery.java`, `mixin/CraftingMenuMixin.java`,
  `client/lore/LoreBookScreen.java`; textures: `tools/make_wing_textures.py`).
- An armor stand wearing Solarium Wings in its chest slot shows them on its back (invisible stands too).
  Crouch and use the stand to pose them: folded, spread, beating, and round again; the pose is kept on the
  wings (`wings/StandWings.java`, `WingLayers.Stand`).
- Solarium Sword rifts: set the sword in a sword pedestal (stone, deepslate, blackstone, sandstone or sunstone;
  half a block, stepping in like a trapezoid, its name on a framed plaque leaning on its front;
  each has its own id and an engraved name, from an anvil or a name tag) and it remembers it; used,
  it opens the sword's memory (a stylized screen of the pedestals it remembers,
  `client/rift/RiftDestinationScreen.java`) and cuts a small rift there (same dimension only), its other end
  opening beside the pedestal, mirrored. Only players pass. The sword's own charge pays for cutting
  (5 s) and keeping the rift open (30 s unenchanted, +20 s per level of Soaring); sneak and use to
  close it early; one rift per sword. It refills on the ground or in a pedestal, 7 s after the rift
  closed, in 5 minutes from empty unenchanted (`rift/SwordRifts.java`, `entity/RiftCut.java`,
  `client/rift/RiftCutRenderer.java`; resources: `tools/make_sword_rifts.py`).
  In the story (book 4), the mages of the islands' world could only travel through a tunnel, longer the farther
  it led; the sword's rifts are instant because it holds more power than they ever had.
- The Soaring rite takes two solarium nuggets, a cloud (it only drops with Silk Touch) and an Essence
  of Magic (a glass bottle used on the air of the Rift Barrens, `rift/RiftEssence.java`).
- Cloudstep Charm (2 clouds, a feather, a string): carried, or in a Curios/Accessories charm slot,
  sneak in mid-air to hold your height over a puff of cloud (`world/CloudCharm.java`).
- The solarium multitool works a square at once: 1x1, 2x2, 3x3, 5x5, 7x7 or 9x9 (sneak and use it in the air
  to change it; shown beside the crosshair). It mines, strips, tills and flattens the whole square across the
  face it is used on; an even square reaches towards the quarter of the face aimed at, and on a wall a square of
  5 or more is raised so it goes only one block below the one aimed at. It skips blocks it cannot mine and
  anything with a block entity (chests and the like). Holding it in the main hand, you never grow hungry. With
  FTB Ultimine in use, it mines only the one block and leaves the rest to Ultimine's selection
  (`solarium/SolariumMultitoolItem.java`, `mixin/PlayerMixin.java`, `client/solarium/MultitoolHud.java`).
- Clouds turn grey while it rains in the Shattered Islands, darker in a storm (`client/world/CloudWeather.java`).
- The books teach: a page read for a few seconds (the book in hand) teaches what it shows, with a
  message over the book: book 1 the wings and how solarium is woken, book 2 the Soaring rite, book 3
  the solarium multitool (crafted from a pickaxe, an axe and a shovel head on sticks; it and its heads
  can only be crafted once learned), book 4 the Solarium Sword (an Essence of Magic, its bottle given back,
  over a Sunheart over a stick, four woken ingots at their sides; likewise only once learned, or by whoever
  had made one before; until the player has made a woken ingot their game calls it a Rift Sword). Those
  recipes, and the multitool, its heads and the sword themselves, show in
  JEI/EMI once learned, whatever their ingredients and whether solarium was found. Until the player has
  had or made them, the dull and woken ingots and the wings' strut and sunheart look unknown (a "?"
  silhouette, "not yet discovered") everywhere, JEI and EMI included; the dull ingot stops looking unknown
  once solarium (ore or raw) is found. The solarium nugget and block stay hidden (creative tab, JEI/EMI)
  until the player has had woken solarium. Books of Soaring, the rite's pages and their anvil uses show
  in JEI/EMI once the rite is read (book 2) or the player has had one. Each book found earns its own advancement for the whole server (online or not), as does the
  first rift opening (`SharedAdvancements.java`). Once a book recipe is read, finding solarium (ore, raw, ingots, nuggets) brings a "Might be of
  use" toast, once for each (`lore/Discovery.java`, `ModTab.java`, `client/lore/UnknownItems.java`).
- Four books, each by a different writer, that open for reading: the Research Log (the scientist
  who found solarium), the Mage's Notes (the Soaring rite), the Miner's Notebook (a miner who dug out the
  sphere and lived through the calamity), and the Last Survivor's Notes (on the knees of the skeleton at
  the rift: how the rift sword was made and sent for help, and the ten years after; they break off in the
  middle of a joke) (`lore/Lore.java`, `client/lore/LoreBookScreen.java`; text:
  `tools/make_lore_pages.py`; pages and drawings: `tools/make_lore_book.py`; icons:
  `tools/make_lore_textures.py`).
- The books open on their cover, with their name on it (all but the Mage's Notes, whose cover was torn off); the
  Research Log ends with a torn leaf, the page under it showing through, and the stubs of torn-out pages by a
  MINE inside the back cover ("cover", "openings", "leaf" in `lore/volume_N.json`).
- The library: once anyone on the server has had a book or the Torn Note in their inventory, every
  player can open it from a button in their inventory (next to the recipe book's), a little shelf with a spine for
  each book found (its tooltip counts them). It opens on a bookcase: the books found stand on the shelf (pick one to
  read), the note hangs on a nail at its side; where one is still missing there is a clean patch in the dust
  (texture: `textures/gui/library.png`, `tools/make_lore_book.py`), and reading
  it there teaches as reading it in hand does (`lore/Library.java`, kept with the world;
  `client/lore/LibraryScreen.java`).
- Nobody can read the books or the note (runes instead of letters and recipes, and no page teaches) until someone
  on the server has opened the Torn Note: while anyone keeps it open, the spell on it turns the writing readable for
  everyone, line by line, in 10 s, after 5 s in which nothing shows but a message (at 1 s) hinting to look closely; closed, it waits where it
  was (`WAIT_TICKS`, `TURN_TICKS` in `lore/Library.java`;
  `client/lore/LoreBookScreen.java`).
- Until a player has made a woken ingot, their game calls the Solarium Wings "Metal Wings" (`wings/SolariumWingsItem.java`).
- All the mod's items are in their own creative tab, "Shattered Islands", in sections (islands,
  solarium, sunstone, lore, creatures), each under a banner like in Create Aeronautics' tab. The tab, and the mod's
  items in the search tab, JEI and EMI, stay hidden until the player has been to the Shattered
  Islands once (`ModTab.java`, `lore/Discovery.java`, `client/TabSections.java`; banners:
  `tools/make_tab_banners.py`). JEI and EMI support is optional; their jars in `libs/` are only for
  compiling. Solarium items, and every recipe that makes or uses them, stay out of JEI and EMI until
  the player has mined solarium ore (or earned the solarium advancement) (`lore/Discovery.java`).
- Solarium: ore (needs an iron pickaxe; drops raw solarium, Fortune works), ingots (raw solarium or the ore,
  in a blast furnace only: an ordinary furnace will not take it), nuggets, a glowing block (works as beacon base) and tools between iron and
  diamond (`solarium/Solarium.java`). Its ore is only ever found in sunstone: in the sword's crater, and in
  island rock as small veins wrapped in a pocket of sunstone, very rarely: one try per chunk that
  comes off a third of the time, veins of 1 to 3, under one ore per chunk of island rock (`SOLARIUM_*`
  in `world/IslandChunkGenerator.java`). Textures: `tools/make_solarium_textures.py` (needs Pillow).
- Sunstone: a warm amber building stone, much more common in island rock than solarium and also
  found in the sword's crater. In a stonecutter (or by crafting) it becomes polished sunstone,
  sunstone bricks, sunstone brick stairs, sunstone tiles, chiseled sunstone, sunstone pillars and the
  glowing sunstone focus (`sunstone/Sunstone.java`;
  textures: `tools/make_sunstone_textures.py`). It replaces the earlier sunstone ore, which turns
  into sunstone in old worlds.
- Rift Barrens: within about 60 blocks of the central rift the land is bare, with no trees, grass
  plants, flowers or ponds (`rift_biome` and `rift_radius` in `biome_source`).
- Cracked blocks: the islands' stone, cobblestone, andesite and dirt are cracked near the islands'
  edges, where the world broke (their sides and the hanging underside, most at the edge and fewer 4
  blocks in), and everywhere near the rift (the Rift Barrens and 12 blocks past it); elsewhere they
  are the vanilla blocks. Cracked ones are blocks of the mod's own that look just like the vanilla
  block (no cracks are drawn on them) and have no items of their own: they drop, and pick as, the
  vanilla block (`world/CrackedBlock.java`, `CRACK_REACH` in `world/IslandChunkGenerator.java`; the
  models: `tools/make_cracked_blocks.py`).
- Void sea at y=30, a little above the middle of the fog. It needs Create Aeronautics (plus its
  dependencies, including Sable); ships float on it.
- Wind: the fog is blown along in streaked banks that rise and fall like a rolling cloud sea (light
  on top, darker in the gaps), faint streaks of air sweep past in the open sky (near the central rift
  they bend towards it and spiral in), and you hear it, softly: a wind loop that swells with the
  gusts, louder in the open than under cover. All three follow the
  same gusts (`client/world/Wind.java`, `VoidFog.java`, `WindStreaks.java`, `WindSound.java`; the sound:
  `tools/make_wind_sound.py`, needs numpy and ffmpeg).
- Inside a cloud, as in powder snow, a frame of white mist creeps in around the screen and a white fog
  closes in, stronger in denser clouds (`client/world/CloudOverlay.java`; frame texture:
  `tools/make_cloud_overlay.py`).
- A sky close to the stars: by day a dark blue veil lies over the whole sky, deeper towards the top,
  so the fog below stands out, and the brightest stars still show faintly; at night a sky box of its
  own (deep navy, a band of glowing blue nebula, crowds of stars) fades in, with twinkling stars on
  top, turning with the time of day. The sun and moon are drawn over it. Rain hides the stars; the
  rift sky covers it all near the central rift (`client/world/StarSky.java`, amounts at the top; night sky
  textures: `tools/make_star_sky.py`, needs numpy and Pillow).
- Rift sky: around the central rift, the starry violet sky of the overworld rifts covers the whole
  sky. It shows fully within 160 blocks of the rift (horizontally) and fades out over the next 120;
  the distance fog turns violet with it. (`BELOW_COVERAGE` below 1 makes it cover only the lowest
  part of the sky, with a soft, ragged edge.) It only shows while you are
  below y=500 (fading out from y=480). `BELOW_*` constants at the top
  of `client/rift/RiftSky.java`.
- Thin air: with Sable installed, air pressure here is 60% of the overworld's at the same height
  (`base_pressure` in `data/shatteredislands/dimension_physics/shattered_islands.json`). Aeronautics
  propellers, hot air burners and steam vents give lift and thrust in proportion to air pressure,
  so ships need about 1.7 times the power to fly here. Pressure still falls with height as in the
  overworld: around the islands (y=70-250) it is about 0.58 down to 0.28, against 0.97 down to
  0.47 in the overworld. An Altitude Sensor shows the exact value. Values above 1 would make
  flying easier, not harder, and propellers ignore pressure above 1.

## Getting there (needs cheats or operator)
In game chat:

    /execute in shatteredislands:shattered_islands run tp @s 0 120 0

From the server console (no slash, use the player's name):

    execute in shatteredislands:shattered_islands run tp PlayerName 0 120 0

Arriving anywhere over the central island (within its radius of 0,0) puts you on its ground at a
random spot near the centre, 4-20 blocks out from the hole's edge, facing the middle. Arrivals through a Nether portal or elsewhere in the dimension are not moved
(distances at the top of `world/ArrivalSpot.java`).

To see the other islands, go past 300 blocks (use creative or spectator mode):

    /execute in shatteredislands:shattered_islands run tp @s 450 220 0

## Rift commands (operators only)

    /shatteredislands rift <x> <z>          a rift opening (the sequence below)
    /shatteredislands rift open <x> <z>     a rift that is open at once (no sequence)
    /shatteredislands rift remove           removes the world's rift (for testing)

Only operators (permission level 2, or cheats on in singleplayer) can use them, and their replies
(where the rift is, or why not) go only to whoever ran them and other operators. The sequence
itself (sounds and messages) is for every player. There can be only one rift per world, and only
in the overworld: run from another dimension, or with a rift already there (opening or open), the
commands refuse and say where the existing one is. `rift remove` takes it away, opening or open,
also from players' screens. Until a new one opens, the central island's rift leads nowhere (it
says so to players who touch it; ships are not taken).

A rift opens in the overworld sky at x, z, at a random height of y=220-249 (`CEILING` and
`HEIGHT_SPREAD` in `rift/RiftEvents.java`; the command reports the height). Never higher than y=249: another
mod in the modpack needs the sky above that kept free, so a rift saved higher in an older world is brought
down to 249. The messages
appear just below the crosshair (not in chat) for about 5 seconds each, at twice the normal text
size and scaled with the GUI, in a bold serif font. The rift (with its height) is stored in the
world's `data/shatteredislands_rifts.dat`.
Sounds come from the rift's direction, including up: below it, they come from overhead.
The crackling is made of overlapping 2-second clips at random pitches (four fine-crackle
variants); as it builds up, heavier crackling and single electric bursts join in more and more
often, and once the cracks spread a warbling signal sounds now and then. The rift opens with a
glass shatter at two pitches and a low crackle.
From the event on, the sky is clear of clouds within 192 blocks of the rift (across the ground; they come
back over the next 128): they part over the event's first 10 seconds and stay away for good once it is
open (`CLEAR_*` in `client/rift/OverworldRifts.java`, drawn by `mixin/client/LevelRendererMixin.java`).
- At once: every overworld player reads that a faint crackling is coming from a direction (from them).
  Within 100 blocks of the rift (`ABOVE_RADIUS`), the messages say it is right above you instead of giving a direction.
- After 5 s: every overworld player hears crackling from that direction. It gets louder for 10 s, then holds.
- After 15 s: players within 500 blocks see that cracks are spreading across the sky.
- After 35 s: a breaking sound for every overworld player, and, within 500 blocks, a message that a strange rift has opened.
  From then on the rift sky shows near it (below).

Rift in the sky: the whole event is visible at the rift's origin point (x, the chosen height, z),
from up to 900 blocks away. From the start, small thin cracks spread from that point; more and
more of them appear (22 in the end), growing longer, thicker and brighter, around a small glow
that swells. 3 seconds before it breaks, the cracks are pulled back into the centre as it flares
up, then it shrinks to a small flickering point and everything waits. When it breaks (with the
breaking sound), the rift bursts out: shattered glass panes like the central island's rift, but 2.5 times as big and
each with its own pattern, grow and fly apart out of the centre while its cracks shoot out again.
It stays open from then on. Timings, size, view distance: top of `client/rift/OverworldRifts.java`.

Travelling through rifts: fly into the centre of an opened rift in the overworld (within 10
blocks of it) and you come out by the central island's rift. Touch the centre of the central
island's rift (within 4 blocks; falling straight down the hole does it) and you come out by the
overworld rift you came through (if you never came through one, the most recently opened rift;
if none has opened yet, it says it leads nowhere). You land on the closest platform: the safe
place to stand nearest to the rift's centre within a 25-block-radius cylinder around it, at any
height (but not so close that the rift takes you again). With none there, you land on the central
island near its hole, or on the ground under the overworld rift. Both ways there is a burst of
particles, a shatter where you leave and a spark where you arrive, no fall damage, and 10 seconds
before you can go through again. Distances and cooldown: top of `rift/RiftTravel.java`.

Ships (with Sable, for example Create Aeronautics) go through both ways. A ship that flies into
an opened overworld rift (any part of it within 10 blocks of the centre) comes out in the sky
islands 250 blocks from the central island's rift. A ship that flies
into the central island's rift (within 6 blocks) comes out in the overworld 100 blocks from the
rift it came through (remembered in the ship's own saved data; if that one is gone, or it never
came through one, the most recently opened rift). Either way it comes out in the direction it was
flying, its centre at the height of the rift it comes out by (y=70 in the Shattered Islands, the rift's
height in the overworld; lower only if the ship would otherwise stick out of the top of the world),
turned the same way and keeping its speed, and cannot go through again for 10 seconds. A ship that
comes into an overworld rift from above or below (moving sideways slower than up or down, or
slower than 1 block per second) instead comes out resting on the northernmost point of the central
island, stopped, its north side 2 blocks in from the edge and its bottom just above the ground or
trees under it (`VERTICAL_SIDEWAYS_SPEED` and `NORTH_INSET` in `compat/SableRiftShips.java`).
Half a second and two seconds after arriving, a ship is set again to where it is, so every game
shows it in the right place (games can miss its first position updates while switching dimension
and show it slightly off until it next moves; `SETTLE_AFTER`). The chunks
where it comes out are loaded (generated if needed) before it arrives and kept loaded for 15
seconds (`ARRIVAL_*` in `compat/SableRiftShips.java`), so it does not stop in unloaded terrain.
A player on or right next to a ship is never taken through a rift alone, even if the ship cannot
go through; they only go with the ship. Players on board come
along, standing where they stood; seated players stay seated; propellers and other moving parts
come along. Players standing on the ship are held at their place on it for a moment after the trip
(until they stand on something, 0.5 to 3 seconds), since their game needs that long to load the
other dimension and the ship; otherwise they would fall while the ship flies on (`HOLD_*` in
`compat/SableRiftShips.java`). Sable cannot move ships between dimensions itself. With Dimensional Sable 1.1 or newer installed
(optional dependency, mod id `dimensional_sable`), it moves them: ships tied to the ship (ropes,
hinges) go through with it, keeping their place, and it never fails because the ship's storage slot
is taken on the other side, since it shares those slots between dimensions. Without it (or with
Dimensional Sable 1.0.x, such as the copy bundled in Create Cosmonautics, which takes Create
contraptions apart), Shattered Islands moves ships itself: ships tied to another ship are not taken (a
message says so); it saves the ship as Sable saves it to disk, loads it in the other dimension and
only then removes the original; if loading fails (for example the storage slot is taken there), the
ship stays where it was. That uses parts of Sable that are not official API, made for Sable 2.0.5;
with a Sable version that lacks them, ships do not go through and the log says why. The log says at
startup which of the two is used. `compat/SableRiftShips.java`, `compat/DimensionalSableWarp.java`.
Building the mod needs the Sable jar in `testmods/` and the Dimensional Sable jar in `libs/` for this.

Rift sky: around every opened rift, a dark violet starry sky with drifting nebula is drawn over
the whole overworld sky, while you are between y=30 and y=500 (fading out over 20 blocks inside
those limits). (`COVERAGE` below 1 makes it cover only a patch centred on the direction of the rift,
with a soft, ragged edge that shifts very slowly.) It shows at full strength within 150 blocks of
the rift (measured horizontally), then fades out over the next 100 blocks. Distant fog turns violet
to match.
When a rift opens, its sky fades in over 4 seconds. It stays for good, also after restarting,
since opened rifts are saved. Coverage, edge, distances, fade-in and fog colour: constants at the
top of `client/rift/RiftSky.java`. The crackling stops.

`~` works for the coordinates. Timings and range are at the top of `rift/RiftEvents.java`,
the messages in `assets/shatteredislands/lang/en_us.json`.

## Languages
All text the mod shows (block, item, mob and biome names, rift messages, command replies,
subtitles) is in English, Ukrainian and Russian: `assets/shatteredislands/lang/en_us.json`,
`uk_ua.json`, `ru_ru.json`. The game picks one by its language setting. Every new text needs an
entry in all three. The rift message font has Cyrillic letters too.

## Changing things
| What | Where |
|---|---|
| Island spacing, sizes, giant chance, gap, empty ring, central island and hole | `data/shatteredislands/dimension/shattered_islands.json` |
| Biome mix, patch size, spawn biome | `biome_source` in the same file |
| Fog under the islands (looks, thickness, wind, near the rift) | constants at the top of `client/world/VoidFog.java`; its top and bottom heights: `world/FogFloor.java` |
| Catching players at the bottom of the fog | `world/FogFloor.java` |
| Day and night length | `world/ShatteredTime.java` |
| Clouds on/off | `clouds` in the same file; cloud-free area around the central island: `CENTRAL_CLOUD_MARGIN` in `world/IslandChunkGenerator.java`; shapes, heights, how many, density thresholds in `world/CloudLayout.java` |
| Cloud looks per density | `assets/shatteredislands/textures/block/cloud_0.png` to `cloud_3.png` |
| Andesite and cobblestone in island rock | `rockAt` in `world/IslandChunkGenerator.java` |
| How much clouds slow you | `world/CloudBlock.java` |
| Rift message position, size, fades | constants at the top of `client/rift/RiftOverlay.java` |
| Rift sky looks | `textures/environment/rift_sky_<face>.png` (six faces); `tools/make_rift_sky.py` rebuilds them (needs Pillow and numpy) and explains which way each face points, if you want to draw your own |
| Rift look (panes, shards, cracks; shared by the central rift and rifts in the overworld sky) | `client/rift/RiftShape.java` |
| Central rift (position, distances, particles, sounds) | `client/rift/CentralRift.java`; the space seen through it is `textures/environment/rift_space.png`, made by `tools/make_rift_sky.py` |
| Rift sounds | clips in `assets/shatteredislands/sounds/rift/`, grouped into sound events in `assets/shatteredislands/sounds.json`; when and how they play: `rift/RiftEvents.java` (the event), `client/rift/CentralRift.java` (the central rift). `tools/cut_rift_sounds.py` cuts the clips again from the original recordings in `sound_sources/` (Pixabay: SoundReality, Universfield), which are not part of the mod |
| Solarium Multitool and head textures | `tools/make_solarium_textures.py` colours Tinkers' Construct's part textures (SlimeKnights, MIT License; the greyscale originals and their source paths are in `tools/tconstruct/`, the license ships as `textures/item/TINKERS_CONSTRUCT_LICENSE.txt`) in the solarium palette |
| Rift font | `tools/make_rift_font.py` rebuilds it (needs Pillow); based on Liberation Serif Bold, SIL Open Font License (`textures/font/RIFT_FONT_LICENSE.txt`) |
| Island heights, lobes, fragments | constants at the top of `world/IslandLayout.java` |
| How far fragments keep from each other and their island | `FRAGMENT_GAP` in `world/IslandLayout.java` |
| Tree shapes | `data/shatteredislands/worldgen/configured_feature/shattered_*.json` |
| Tree mix per forest | `configured_feature/shattered_oak_forest_trees.json`, `shattered_spruce_forest_trees.json` |
| Pond size | `configured_feature/shattered_pond.json`; how often: `placed_feature/shattered_pond.json` |
| Leaf colours | `LEAF_COLORS` in `ClientSetup.java` |
| Void sea height (Aeronautics ships float on it; keep it inside the fog) | `start_y` in `data/shatteredislands/end_sea/shattered_islands.json` |
| Air pressure (Aeronautics lift and thrust) | `base_pressure` in `data/shatteredislands/dimension_physics/shattered_islands.json` |
| Island blocks | `ModBlocks.java` and the `Sky*Block.java` files |
| Island block textures (stone, dirt, grass, logs, leaves, plants) | `tools/make_island_textures.py` (needs numpy and Pillow), or edit `textures/block/shattered_*.png` |
| Animal shapes | `ShatteredAnimalRenderers.registerLayers` in `client/ShatteredAnimalRenderers.java` |
| Animal textures (pig, saddle, cow, sheep, wool) | `tools/make_animal_textures.py`, or edit `textures/entity/shattered_*.png` |
| Rift sword look | the Solarium Sword's own model, `models/item/solarium_sword.json`, blown up (`client/RiftSwordRenderer`) |
| Sun and moon (cracked by the rift; size `SUN_SIZE`, `MOON_SIZE` in `client/world/StarSky.java`) | `tools/make_sun_moon.py`, or edit `textures/environment/sun.png`, `moon_phases.png` |
| Rift sword fall speed, crater size, ore in the crater | constants at the top of `entity/RiftSword.java` |
| Solarium tool stats | `TIER` in `solarium/Solarium.java` |
| How common solarium ore and sunstone are in island rock | `SOLARIUM_*`, `SUNSTONE_*` in `world/IslandChunkGenerator.java` |
| What grows in each biome, mobs | `data/shatteredislands/worldgen/biome/shattered_*.json` |

All `data/` paths are under `src/main/resources/`.

Generation changes only show in chunks that have not been generated yet, so test them in a new world.

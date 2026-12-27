# KineticServer

Mechanical power for Minecraft that runs **entirely on the server**: shafts, cogwheels,
gearboxes, water wheels, windmills you build out of real blocks, bearings, mills, presses,
drills, fans, depots and conveyor belts.
There are no client mods. Players join with a vanilla client and the server pushes a
small resource pack on join, the same way big minigame servers do it.

Built for **Paper 26.4** (Java 25).

![Machines in a vanilla 26.4 client](docs/in-game.png)

## How it fakes being a mod

| Mod feature | How this plugin does it |
| --- | --- |
| Custom blocks | A **barrier** block for collision, plus one or more **item display** entities that draw the machine. |
| Custom models and textures | Every item is a vanilla clock with an `item_model` component pointing into the resource pack. |
| Creative tab | Creative tabs are built into the client, so `/kinetic menu` opens a chest with every item instead. |
| Ponder screen | A vanilla client can't open a custom screen, so the scene is built in the world: a small stage of display entities in front of the player that only they can see. While it plays, blocks and machines where it stands are hidden from that player's view (and only theirs). Captions are text displays, the progress bar is a boss bar, and the controls are clickable chat buttons. |
| Moving structures (contraptions) | A bearing lifts the blocks built on its front out of the world and draws each one with a **block display** entity. Turning the structure means sending every display a new rotation; when it stops, the blocks go back into the world at the nearest quarter turn. |
| Spinning parts | The server sends a target rotation to the display entity and the client interpolates towards it, so the spin is smooth without a packet every frame. |
| "Download the mod" | The plugin zips its own resource pack and serves it **on the game port**: a connection that starts with an HTTP request gets the zip, everything else goes to Minecraft as usual. Players get the normal "this server uses a resource pack" prompt. |
| Breaking blocks | Survival players can't break barriers, so mining is simulated: the server plays the crack animation and pops the machine off. |
| Saving | Machine data is stored in the chunk's persistent data. The display entities aren't saved; they're rebuilt when the chunk loads. |

## Install

1. Drop the jar from [`dist/`](dist/) into `plugins/` (remove any older `KineticServer-*.jar` first).
2. Restart. Players get the pack when they join. Nothing else to open or upload: the pack
   is downloaded from the same address and port players join with.

In creative, `/kinetic menu` gives you the items (click for one, shift-click for a stack).
In survival, craft them; the recipes are in the recipe book.

New players get a **Kinetic Guide** when they first join (turn that off with
`guide.give-on-first-join: false` in `config.yml`).

## Ponder scenes and the guide

![A ponder scene for the mixer and basin](docs/ponder.png)

Every machine has a short animated scene that shows how it works, like a ponder screen:

- **Right-click a machine with the Kinetic Guide** to watch its scene.
- **Right-click anywhere else** with the guide (or run `/kinetic ponder`) to pick a machine
  from a menu. In that menu, right-click an icon to read its page instead.
- `/kinetic ponder <item>` plays one directly, for example `/kinetic ponder mixer`.

The scene plays on a small stage in front of you, with captions pointing at the parts and
a progress bar at the top. Chat buttons let you skip to the next step, replay, close it or
pick another machine. Only you see it. Blocks and machines where it stands are hidden from
your view while it plays, and come back when it ends; the world itself doesn't change. It
closes 30 seconds after it finishes, or when you walk more than 24 blocks away.

The guide is also a written book with a page for every item (what it does, its stress use
and its recipe). Read it with `/kinetic guide`, or `/kinetic guide <item>` for one page.
A crafted guide shows one page until you first use it, then fills in. When a plugin update
changes the pages, an older copy updates the next time you use it.

### If machines show up as purple and black cubes

That means the player's game didn't get the resource pack. The console says why, e.g.
`Steve could not download the resource pack from http://...`.

- **Players join through Velocity/BungeeCord or a tunnel:** the address they type leads to
  the proxy, not to this server. Set `resource-pack.public-address` to an address that
  reaches this server directly, or use `mode: external`.
- **The player turned server packs off:** Multiplayer, select the server, Edit, set
  "Server Resource Packs" to Enabled.
- `/kinetic pack` re-sends the pack; `/kinetic pack status` (admins) shows the URL each
  player was sent.

Other options in `config.yml`: `mode: separate-port` serves the pack on its own port (8163)
instead; `mode: external` uses a link you host yourself (upload
`plugins/KineticServer/kinetic-pack.zip`); if you already run a server resource pack, merge
the zip's `assets/kinetic` folder into yours and set `mode: off`.

## Kinetics in 30 seconds

- **Sources** make rotation (RPM) and **stress capacity** (SU).
- **Consumers** use stress: `SU per RPM × their speed`. If total use exceeds capacity, the whole network
  stops and smokes (**overstressed**).
- **Shafts** pass rotation straight through. **Cogwheels** next to each other mesh and reverse direction.
  A **large cogwheel** meshes diagonally with small ones, and the small one spins **twice as fast**
  (it also uses twice the stress downstream).
- A **gearbox** connects all six sides; straight-through output is reversed.
- Two sources turning against each other, gears locked in a loop, or anything above 256 RPM
  **jams** the network.
- Hold a **Wrench** and look at a machine to see speed and stress in the action bar.

### Placement helpers

Placing things against machines puts them where you most likely want them
(sneak while placing to skip this and place plainly):

- a shaft, cogwheel, clutch, gearshift or gauge against the **side of a shaft line**
  goes on the end of that line (the end nearest where you clicked)
- a conveyor against the **top or end of a belt** laid block by block makes the belt longer
- a cogwheel against a large cogwheel goes in the diagonal spot where they mesh;
  same-size cogwheels against a rim go where they mesh
- a crushing wheel against a crushing wheel's side goes across a one-block gap, paired
- a sail against a sail grows the blade
- A **clutch** disconnects while it gets redstone; a **gearshift** reverses everything past it.
  A **speedometer** and **stressometer** are shafts with a dial.

## Windmills and bearings

1. Place a **Windmill Bearing** against a wall or tower (it faces away from the face you click),
   and run a shaft out of its back.
2. On its front, build blades out of **Sails** (or any wool) and whatever else you like:
   every block connected to the block in front of the bearing comes along, up to 256.
   Placing a sail against a sail grows the blade across the same plane.
3. Right-click the bearing with an empty hand. The build turns. Right-click again to stop:
   the blocks are put back, snapped to the nearest quarter turn.

![A 32-sail windmill turning](docs/windmill.png)

Speed is a quarter RPM per sail (at least 8 sails), up to half again as fast high up and in
storms, capped at 24 RPM. Each sail adds stress capacity too. Sneak + right-click (empty
hand) reverses it. Right-click a placed sail with a dye to colour it.

A **Mechanical Bearing** works the same way but is driven by a shaft from behind, so it
turns anything at the network's speed (a carousel, a rotating door, a turntable). It uses
2 SU/RPM plus 1 for every 16 blocks.

Chests and barrels come along with what's in them. Other blocks that hold items or text
(furnaces, signs, banners...) aren't picked up, and neither are machines, except the tools
below. A build touching the ground is usually too big, so keep a gap underneath.

### Tunnel bores and harvester arms

![A bore cart drilling through a stone wall](docs/bore-cart.png)

**Rotary Drills**, **Mechanical Saws** and **Mechanical Harvesters** built onto a bearing's
build work as it turns:

- **Tunnel bore:** a mechanical bearing with drills on its front, facing a wall. The drills
  sweep a ring and dig out the whole face; the bearing pauses while a drill is part way
  through a block.
- **Tree cutter:** saws on a turning build fell the trees they swing into.
- **Harvester arm:** a bearing facing up with an arm of blocks and a harvester on the end,
  facing down over a field, picks and replants the ring of crops it sweeps.

Put a chest or barrel on the build and what the tools dig or pick goes into it (it comes
back down with the blocks when you stop the bearing). Without one, or once it's full, drops
land on the ground. Tools only break what the player who started the bearing could break,
and only while they're online.

## Minecart contraptions

1. Put a **Cart Assembler** in the ground and a rail on top of it, part of your track.
2. Build on top of that rail: every block connected to the block above the rail comes along
   (up to 256, same rules as bearings).
3. Power the assembler with redstone. The next minecart that rolls over it (or is placed on
   it) picks the whole build up and carries it. The blocks turn with the cart on curves.
4. A second, **unpowered** Cart Assembler further along the track stops a loaded cart and
   puts the build back down on its rail, turned to match the way the cart was going.

Nobody can ride a loaded cart (the blocks take the seat). Breaking or killing a loaded cart
puts its blocks down where it is (anything that doesn't fit drops as items). A loaded cart
keeps its blocks through chunk unloads and restarts. Furnace minecarts can carry builds too.

### Machines on carts

A cart also picks up these machines when they're part of the build, and they keep working
while it moves:

- **Windmill Bearing**: assemble its sails first (right-click it), then load it. It keeps
  turning in the wind as the cart rolls, like a propeller or a travelling windmill.
- **Mechanical Bearing**: assemble what's on its front first. On a cart it's geared to the
  wheels: it turns while the cart moves (a quarter turn per block, up to 24 RPM), backwards
  when the cart backs up, and stops when the cart stops. No power source needed.
- **Rotary Drill**: mines whatever the cart runs it into. The cart waits while it drills
  each block, then carries on. It won't touch rails.
- **Mechanical Saw**: cuts trees (the whole tree), bamboo, sugar cane, cactus, melons and
  pumpkins that it passes.
- **Mechanical Harvester**: picks ripe crops it passes and replants them (wheat, carrots,
  potatoes, beetroot, nether wart, cocoa), takes berries off bushes, and cuts sugar cane,
  cactus and bamboo above the bottom block. The build starts one block above the rail, so
  hang a harvester off the side of the build facing down, over crops growing beside the
  track.
- **Tunnel bore**: a mechanical bearing with drills on its front, pointing along the track.
  When the drills hit something the cart stops, and the bore keeps turning until a whole
  turn finds nothing more in front; then the cart carries on. A 3×3 bore digs a 3×3 tunnel.
- **Chests and barrels** ride along with their contents, and catch whatever the drills, saws
  and harvesters dig up. With no chest (or a full one), drops fall where the block was.

A bearing that isn't assembled just rides along with the blocks on its front fixed in place.
When the cart unloads, the machines go back down turned to match, and assembled bearings keep
their builds (a windmill starts turning again on the spot). Drills and saws only break
blocks the player who placed the Cart Assembler could break, and only while that player is
online (assemblers placed by `/kinetic place` have no owner, and their carts always drill).

## Pistons, pulleys and gantries

These move a build in a straight line: doors, drawbridges, lifts, and drill rigs that run
along a track.

- **Mechanical Piston**: line **Extension Poles** up behind it (each is a block of reach, up
  to 32) and build on its front. Turn it one way and it pushes the build out, stretching its
  pole; turn it the other way and it pulls it back. Power it from any side but the front and
  back.
- **Rope Pulley**: hang a build below it. Turn it one way to lower the build on a rope (up to
  192 blocks), the other way to wind it back up. Power it at either end of its axle.
- **Gantry**: lay a line of **Gantry Shafts** as a track and place a **Gantry Carriage** on
  the side of one. Build on the carriage's front. While the track turns, the carriage carries
  the build along it (which way depends on the spin) and puts it down at the end of the
  track or when the track stops. Drills and saws on it work as it goes.

What comes along works like Create's rules, not the bearing's "everything connected":

- the block on the machine's front, and whatever is stuck to it;
- **slime and honey blocks** stick to every block around them, except further out in front
  (so a lift's slime doesn't pick up the floor when it lands);
- torches, lanterns, rails, carpets, signs and the like come with the block they're on;
- a **Chassis** takes along the blocks on its sticky (green) sides, and chassis next to each
  other always hold together. Click a side with an empty hand to switch it on or off; sneak to
  switch the side opposite (for one that's covered). Each right-click with the wrench makes
  every sticky side take one more block in a row, up to 8, so one column of chassis can hold a
  door 17 blocks wide. A new chassis copies the settings of one it's placed beside. The
  bottom starts out off so a door doesn't take the floor; switch off any other side that
  touches a wall or door frame that should stay put;
- **Super Glue** sticks anything else together: right-click one corner, then the opposite
  one, and every block in that box is glued (up to 24 blocks a side). Sneak + right-click a
  glued block to unglue it. While you hold the glue you see outlines of the glue nearby, and
  glue moves with the build;
- a piston also shoves whatever is in a straight line ahead of it.

A build moves faster the faster the shaft turns (32 RPM is about a block and a quarter a
second, up to about ten at 256 RPM) and stops at the first block in the way. Players and
mobs standing on a moving build ride along. Builds only move while the player who placed
the machine is online, and only take blocks (and let drills break blocks) that player could
break. Machines placed by `/kinetic place` have no owner and always move.
Pistons and pulleys remember how far out they are through restarts, and anything moving
when the server stops is put down first. While a build is moving its blocks have no
collision, so riders are held up by the plugin rather than standing on real blocks.

## Belts between shafts

Hold Conveyor Belts and right-click a level shaft, then a second shaft in line with it (the
two must point the same way, with the second straight out from the first one's side). The
second shaft can be level with the first or exactly 45° up or down from it: as many blocks up
as along. While you aim, dots show where the belt will go, red where something's in the way.
The shafts become the belt's **pulleys**, the only parts that take a shaft, and the belt
fills in between: one Conveyor Belt per block, up to 20 blocks counting both ends. Click the
first shaft again to cancel.

Breaking any part of the belt (by hand or with a sneaking wrench) takes the whole belt down,
gives all its belts back and leaves the two shafts. The wrench doesn't turn a connected belt.

Level belts carry items, mobs and players the same as before. On a **45° belt**, items are
picked up onto the belt and ride its slope, then come off at the far pulley onto a belt
beyond it, into a chest or machine, or onto the floor; they stay on the belt through
restarts, and drop where they were if it's broken. Players and mobs are pushed along and
hop up the steps going uphill. Belts in a line still drive each other, so a level belt can
feed into the foot of a slope.

Sneak to lay belt one block at a time the old way (shafts on the sides of any segment).

## Mechanical arms and item vaults

A **Mechanical Arm** carries items from block to block, so a factory doesn't need long funnel
chains.

1. Hold the arm and right-click the blocks it should use. Once makes a block an **input**
   (outlined blue), again makes it an **output** (orange), and again clears it. It works with
   chests, barrels, furnaces (fuel and ingredients go in the right slots, results come out of
   the result slot), hoppers, shulker boxes, depots, belts, basins, mills, saws, deployers and
   item vaults. Up to 16 blocks.
2. Sneak and place the arm within 5 blocks of them. Its action bar says how many it linked.
3. Power it from below. It swings faster the faster it turns (about one swing a second at
   32 RPM), at 2 SU/RPM.

It takes from its inputs in turn and only picks up what an output has room for, putting it
into the outputs in turn. Right-click a placed arm with a **wrench** to change its targets
(right-click the arm again when you're done), or with an empty hand to see them for a few
seconds. A target that's broken stays on the list, so a block put back in the same spot is
used again.

An **Item Vault** holds 27 stacks. Vaults placed next to each other (in any direction) join
into one store of up to 64 blocks, and their frames merge into one big box. Funnels, belts,
arms and hoppers put items in and take them out (a hopper below pulls items out, a hopper
pointing into it feeds it). Right-click a vault to look inside: each block is a page, and
the arrows at the bottom turn the pages. Breaking a block drops what's in it.

## Items

| Item | What it does |
| --- | --- |
| Shaft | Carries rotation along its axis. |
| Cogwheel / Large Cogwheel | Gear meshing, direction reversal, 2:1 speed change. |
| Gearbox | Relays rotation out of all six faces. |
| Clutch | A shaft that disconnects while it gets a redstone signal. |
| Gearshift | A shaft whose far side turns backwards while it gets a redstone signal. |
| Speedometer | A shaft with a dial reading its speed (full scale 256 RPM). |
| Stressometer | A shaft with a dial reading how much of the network's stress capacity is used. |
| Hand Crank | Right-click to turn (sneak for reverse). 32 RPM, 256 SU while cranked. |
| Water Wheel | Turned by flowing or falling water around its rim. Placed against a wall or shaft it stands up; placed on the ground it lies flat (a vertical axle) and wants a current running past one side. Water pushing the same way on both sides cancels out, so put wheels at the edge of a stream, not in the middle. Up to 16 RPM, 16 SU/RPM. |
| Large Water Wheel | Three blocks across. Turned by water moving through the eight blocks around its middle (which must be clear: air or water) or just past the outside of its rim. Slower but much stronger: up to 8 RPM, 64 SU/RPM. Stands up or lies flat like the small wheel. Standing, send a waterfall down one side (water poured on top runs down both sides and cancels out); lying flat, dig it in beside a stream. |
| Windmill Bearing | Turns sails built on its front (see above). A quarter RPM per sail, up to 24 RPM. |
| Mechanical Bearing | Turns whatever is built on its front at the shaft's speed. |
| Sail | Blade material for windmills. Dye it in place. |
| Infinite Motor | Admin-only source, unlimited stress. Right-click / sneak-right-click to change speed. |
| Crushing Wheel | Place two with a one-block gap between them and power one: they turn each other, in opposite directions. Items dropped into the gap or onto the wheels are crushed and fall out underneath (into a chest, depot, mill or belt below, or onto the floor). More from ores than the mill (plus a little stone), and it also breaks down diamond and emerald ore, ancient debris, raw ore (into nuggets: about a sixth more metal than smelting), deepslate, tuff, prismarine, quartz and amethyst blocks. Mobs in the gap get hurt. 6 SU/RPM each. |
| Grinding Mill | Grinds items dropped on top or fed by conveyor: ores (extra raw ore), cobble → gravel → sand, flowers → dye, bones, blaze rods, wool → string... Output goes to a neighbouring chest, mill or conveyor. Power from below or from meshing cogwheels. |
| Power Press | Presses what is directly below it: a **Depot**, items riding a **Conveyor Belt**, or items lying on the ground. A whole stack per stroke: ingots → sheets, 9 nuggets → ingot, sugar cane → paper, etc. |
| Rotary Drill | Breaks the block in front of it (iron-pickaxe drops). Hurts mobs in the way. |
| Mechanical Saw | Facing sideways: fells the whole tree in front of it (only natural trees, so it won't eat your house), and cuts bamboo, sugar cane, cactus, kelp, melons and pumpkins. Facing up: saws logs dropped on it into planks (6 per log), output like the mill. 4 SU/RPM. |
| Mechanical Harvester | Needs no power: works when it moves, built onto a minecart contraption or a bearing's build. Picks ripe crops in its own space and the one it faces, and replants them; takes sweet berries; cuts sugar cane, cactus and bamboo (leaving the bottom block), melons and pumpkins. |
| Industrial Fan | Pushes or pulls entities. Air through **lava, fire or a lit campfire** smelts items in the flow; air through **water** washes them (gravel → flint + iron nuggets, concrete powder → concrete, dyed wool → white...). |
| Conveyor Belt | Half a block tall. Right-click a shaft, then another in line with it, to connect a belt between them, level or at 45° (see **Belts between shafts**); sneak to lay it block by block. Carries items, mobs and players. Delivers into chests, hoppers, furnaces, mills and depots at the end. Belts in a line drive each other. 1 SU/RPM per block. |
| Depot | Half-height stand that holds one stack. Right-click to put items on or take them off; items dropped on it or delivered by a belt land on it. A press above works on it, and the results wait on the depot. |
| Basin | Needs no power. Half a block tall: items dropped or thrown in land on its floor, and belts, funnels and right-clicks put items in too. A **Mechanical Mixer** above it works on what it holds. Finished items go straight into a chest or depot underneath, or wait in the basin for a funnel (or an empty hand) to take them out. |
| Mechanical Mixer | Sits on top of a basin and stirs its contents into anything a **shapeless** crafting recipe makes from them: dyes (red + yellow → orange), concrete powder, books, fire charges, stews, mossy cobblestone, even shapeless machine recipes. It also makes two things crafting can't: 4 dirt + a water bucket → 4 mud, and 2 sand + 2 gravel + a water bucket → 4 clay balls (the bucket comes back empty). One batch at a time, longer for recipes with more ingredients (about 4 s for concrete powder at 32 RPM). Power from above or from meshing cogwheels. 4 SU/RPM. |
| Deployer | An arm that uses the item it holds the way a player's hand would, on the block in front of it (or, if that space is empty, on the block beyond it, so it can work on the ground from two blocks up). Right-click it with an item to load it (a different item swaps); an empty hand takes the item back. Funnels and belts can refill it. **Use mode** places blocks, plants seeds and saplings, bone-meals crops, tills dirt with a hoe, makes paths with a shovel, strips logs with an axe, fills and empties buckets, lights things with flint and steel, shears sheep, milks cows and goats, and feeds animals. Facing a **depot**, it strips logs with an axe or waxes copper with honeycomb, one item per reach. **Punch mode** (sneak + right-click with an empty hand; the band turns red) mines what's in front at the speed of a player with the same tool, and hits mobs with it (never players). Tools wear out and Unbreaking counts. Filled buckets and milk wait inside for a funnel or a hand. 4 SU/RPM. |
| Funnel | Needs no power. Place it against a chest, furnace, depot, basin or machine: it takes items out and puts them in front of it (into a chest or machine, onto a belt, or onto the ground). Right-click with an empty hand to flip it: it then pulls items lying in front of it into what's behind. Redstone pauses it. |
| Mechanical Arm | Carries items from the blocks marked as its inputs to those marked as its outputs, within 5 blocks. Powered from below. 2 SU/RPM. See [Mechanical arms and item vaults](#mechanical-arms-and-item-vaults). |
| Item Vault | Needs no power. Holds 27 stacks; vaults side by side join into one store of up to 64 blocks. Funnels, belts, arms and hoppers use it. Right-click to look inside. |
| Cart Assembler | Needs no rotation. Goes under a rail. Powered by redstone, it loads the build above the rail onto the next minecart; unpowered, it stops a loaded cart and unloads it. See [Minecart contraptions](#minecart-contraptions). |
| Mechanical Piston | Pushes the build on its front out and pulls it back, a block of reach per Extension Pole behind it. 2 SU/RPM while moving, plus 1 per 16 blocks. See [Pistons, pulleys and gantries](#pistons-pulleys-and-gantries). |
| Piston Extension Pole | Lined up behind a Mechanical Piston, each one is a block of reach (up to 32). |
| Rope Pulley | Lowers the build hanging below it on a rope and winds it back up (up to 192 blocks). Riders come along: a lift. |
| Gantry Shaft | A shaft with a rack: the track for a Gantry Carriage. Passes rotation on like a shaft. |
| Gantry Carriage | Goes on the side of a gantry shaft and carries the build on its front along the track while the shaft turns. |
| Chassis | A frame for doors, lifts and moving rooms: pistons, pulleys and gantries take along up to 8 blocks in a row on each sticky side. Empty hand: switch a side (sneak: the opposite one). Wrench: reach. Rides on bearings and carts too. See [Pistons, pulleys and gantries](#pistons-pulleys-and-gantries). |
| Super Glue | Glues every block in a box together so pistons, pulleys and gantries move them as one. Sneak + right-click to unglue. |
| Wrench | Right-click: rotate a machine. Sneak + right-click: pick it up. |
| Machine Casing, Iron/Copper/Gold Sheet | Crafting materials. |

## Recipes

All recipes are in the recipe book (players learn them on join).

| Result | Recipe |
| --- | --- |
| 2× Machine Casing | iron nuggets in the corners, planks on the sides, andesite in the middle |
| 8× Shaft | 2 iron ingots stacked vertically |
| 2× Cogwheel | shaft surrounded by 4 planks (plus shape) |
| Large Cogwheel | cogwheel surrounded by 4 planks (plus shape) |
| Gearbox | machine casing + cogwheel (shapeless) |
| Clutch | machine casing + shaft + redstone (shapeless) |
| Gearshift | machine casing + cogwheel + redstone (shapeless) |
| Speedometer | machine casing + shaft + compass (shapeless) |
| Stressometer | speedometer + iron sheet (shapeless) |
| Hand Crank | 3 planks on top, shaft below the right one |
| Water Wheel | shaft surrounded by 8 planks |
| Large Water Wheel | water wheel in the middle, logs on the sides, planks in the corners |
| Windmill Bearing | wooden slab / machine casing / shaft, stacked vertically |
| Mechanical Bearing | iron sheet / machine casing / shaft, stacked vertically |
| 2× Sail | stick, wool, stick in a row |
| 2× Crushing Wheel | shaft in the middle, cobblestone on the sides, iron sheets in the corners |
| Grinding Mill | grindstone + machine casing + cogwheel (shapeless) |
| Power Press | shaft / machine casing / iron block, stacked vertically |
| Rotary Drill | iron sheets top, left and right; iron ingot centre; casing bottom |
| Industrial Fan | copper sheets top, left and right; shaft centre; casing bottom |
| Mechanical Saw | iron sheets top, left and right; shaft centre; casing bottom |
| Mechanical Harvester | three iron sheets on top; iron sheet / machine casing / iron sheet below |
| 2× Funnel | iron sheet above dried kelp |
| Mechanical Arm | iron nugget, copper sheet, iron nugget on top; shaft centre; machine casing bottom |
| Item Vault | iron sheet / barrel / iron sheet, stacked vertically |
| Cart Assembler | rail / machine casing / redstone, stacked vertically |
| Mechanical Piston | piston / machine casing / shaft, stacked vertically |
| 4× Piston Extension Pole | iron ingot / planks / iron ingot, stacked vertically |
| Rope Pulley | machine casing / wool / iron sheet, stacked vertically |
| 4× Gantry Shaft | iron sheet / shaft / iron sheet, stacked vertically |
| Gantry Carriage | wooden slab / machine casing / cogwheel, stacked vertically |
| 4× Chassis | log / machine casing / log, stacked vertically |
| Super Glue | 2 slime balls + iron sheet (shapeless) |
| 4× Conveyor Belt | 3 dried kelp on top, shaft / casing / shaft below |
| Depot | machine casing + smooth stone slab (shapeless) |
| Basin | andesite in a U shape (`A _ A` / `A X A`) with an iron sheet in the bottom middle |
| Mechanical Mixer | cogwheel / machine casing / iron sheet, stacked vertically |
| Deployer | shaft / machine casing / copper sheet, stacked vertically |
| Wrench | nugget _ nugget / _ ingot _ / _ stick _ |
| Kinetic Guide | book + cogwheel (shapeless) |

Sheets only come from the Power Press, so a press comes before drills and fans.

## Commands

| Command | Permission |
| --- | --- |
| `/kinetic menu` (item menu; taking items needs creative or admin) | everyone |
| `/kinetic ponder [item]` (watch a machine's scene; no item opens the picker), `/kinetic ponder next\|replay\|close` | everyone |
| `/kinetic guide [item]` (read the guide, or one item's page) | everyone |
| `/kinetic list`, `/kinetic pack` (re-send the pack) | everyone |
| `/kinetic give <item\|all> [amount] [player]` | `kinetic.admin` |
| `/kinetic place <machine> <x> <y> <z> [facing/axis]` | `kinetic.admin` |
| `/kinetic info [x y z]`, `/kinetic stats`, `/kinetic pack status` | `kinetic.admin` |

## Building

```bash
mvn package
```

Needs JDK 25. The jar lands in `target/`. The resource pack lives in
`src/main/resources/pack/` and is generated by a script; edit the script, not the JSON:

```bash
python3 tools/generate_pack.py
```

`tools/preview_models.py <client.jar> out.png` renders rough flat-shaded previews of the
models without starting the game (see [`docs/models-preview.png`](docs/models-preview.png)).

## What's been tested

On a real Paper 26.4 server, driven from the console:

- the plugin loads, builds the pack and serves it on the game port with a matching SHA-1,
  while server-list pings and logins on that port keep working
- speed propagation through shafts, gearboxes, cogs and large cogs
- mill grinding, drill mining, fan smelting and washing, the press stamping items on a moving
  conveyor, and the conveyor delivering into a chest
- jam detection, stress numbers, and machines surviving a restart

With a vanilla 26.4 client joining that server:

- the pack downloads and loads; every machine and item icon renders with its textures
- `/kinetic menu`: shift-click gives a stack, click builds up a stack on the cursor
- placing machines by right-clicking, and mining them in survival (crack animation, drop)
- turning the hand crank, the wrench's speed/stress readout, and pick-block in creative
- the press on a depot and on a moving belt (whole stacks, no double pressing)
- assembling a 32-sail windmill and a mechanical-bearing turntable by right-clicking, watching
  them turn, stopping them (blocks come back snapped to the grid), and an assembled windmill
  surviving a server restart
- dyeing sails, growing a blade by clicking a sail, and a cogwheel snapping to a large one
- the saw felling a 6-log oak and sawing dropped logs into planks; a clutch cutting power
  and a gearshift flipping the direction under redstone; both gauges' needles; a funnel
  emptying one chest into another, then (flipped by right-clicking) pulling dropped items
  into a chest, and pausing under redstone
- a crushing wheel pair driving each other, crushing cobblestone and iron ore from the gap
  and the wheel tops into a chest below; a large water wheel turned by a one-sided waterfall
  (6 RPM, 384 SU) and stopping when a block is in its way; the shaft, belt and crushing
  wheel placement helpers, and sneaking to skip them
- a minecart rolling over a powered cart assembler picking up a 5-block build, carrying it
  round a curve (the blocks turn with it), and an unpowered assembler stopping it and putting
  the build down turned to match; a loaded cart keeping its blocks through a restart, and
  killing it putting them back down
- water wheels lying flat: a small wheel and a large wheel beside a stream (8 RPM each), a
  wheel placed on the ground from the client lying flat, and wheels in the middle of a wide
  stream staying still with the "cancels out" hint; the standing large wheel still turning
- machines on a minecart: an assembled 8-sail windmill facing forward and a mechanical
  bearing with an L-shaped build on top, both turning while the cart rode round a curve,
  and put back assembled (the windmill turning again) at the unloading assembler; a drill
  and a saw on a cart boring through stone, cobblestone and dirt across the track (the cart
  waits for each block), felling a tree beside it, and drilling again after the curve; a
  parked cart with a bearing and a drill surviving a restart, then drilling and unloading
- a mixer over a basin making red concrete powder (a funnel moved it into a chest) and 64 lime
  concrete powder in a row; another making mud with its output and the empty bucket dropping
  into a chest below; orange dye from red and yellow; a book; items shown lying in the basin;
  right-clicking leather into a basin and taking everything out with an empty hand; basin
  contents surviving a restart
- deployers: placing cobblestone, tilling grass, planting wheat on watered farmland,
  bone-mealing wheat to full growth (and then stopping), shearing a sheep, milking a cow
  with a stack of buckets, filling a bucket from water in front, stripping a depot's oak logs
  with an axe; in punch mode, mining stone with an iron pickaxe (cobblestone drops, crack
  animation) and hitting a pig to death; loading them by right-clicking from the client,
  switching modes with sneak + right-click, the arm reaching out with the tool pointing
  forward, and everything they hold surviving a restart
- a tunnel bore: a mechanical bearing with three drills (assembled from the client) clearing a
  3×3 stone face and dropping 9 cobblestone into a chest on its build, and the chest coming
  back down with them when the bearing was stopped
- a bore cart: a cart carrying a chest and an assembled bearing with three drills ran into a
  2-block-thick stone wall, stopped, bored a full 3×3 tunnel through it and carried on to the
  unloader with all 18 cobblestone in its chest; another parked part way with 9 cobblestone,
  survived a restart, and unloaded with them
- a harvester cart beside a row of ripe wheat, carrots and potatoes: every ripe crop picked
  and replanted, the unripe one left, and the harvest (wheat, seeds, carrots, potatoes) in the
  cart's chest
- a harvester on the end of an arm on a powered bearing, picking and replanting the ring of
  wheat it sweeps
- belt arrows pointing the way things move, and close-ups of cogwheels, the large cogwheel,
  crushing wheels and the saw with no flickering faces
- ponder scenes for every machine (24 written scenes plus a generic one for the rest), with captions
  beside the stage, highlights, the progress bar, and the chat buttons (next step, replay,
  close) clicked from the client
- right-clicking a machine with the guide playing its scene, right-clicking the air opening
  the machine menu, and the menu's left-click (scene) and right-click (that item's page)
- a scene started facing a crafting table, and one started by clicking a machine in a wheat
  field: the table, the machine and the crops were hidden from view while it played, and
  all came back on close
- crafting in survival from the client: a gearbox from casing and cogwheel, and a guide
  from book and cogwheel (one page, then the full 67 pages after the first right-click)
- a mechanical piston with three poles pushing a build out three blocks, its pole stretching,
  and pulling it back; blocks not stuck to the front left behind
- a rope pulley lowering a slime platform nine blocks and winding it back up with a player
  riding it both ways, and the floor under the slime left alone when it landed
- a gantry carriage with a slime block, planks and a drill riding the length of its track,
  drilling through stone and cobblestone in its way, and landing at the end
- Super Glue from the client: gluing a 2×2 plank platform with two clicks, the pulley taking
  all four planks down and back up, then sneak-clicking to unglue and only the plank under
  the pulley moving
- the piston, pulley and gantry ponder scenes
- item vaults from the client: five blocks joined in an L and a stack with one frame round the
  outside, the menu's page arrows and its "block 4 of 5" readout, a hopper below pulling
  items out, a hopper pointing in feeding diamonds, a funnel taking items out, its contents
  surviving a restart, and breaking it in survival dropping everything inside
- a mechanical arm from the client: marking a chest as input and a depot and vault as
  outputs, sneak-placing it on a motor (it reported the 3 targets), moving 16 iron
  ingots to the depot and the cobblestone to the vault, unmarking the depot with a wrench,
  keeping its targets through a restart, and going back to work when a broken output vault
  was replaced
- the arm and vault ponder scenes
- belts connected between shafts from the client: a 9-block level belt (it took 9 belts in
  survival) carrying iron into a chest; a 45° belt rising 5 blocks carrying gold and diamonds
  up into a chest, fed by level belts at its foot; one dropping 5 blocks into a chest; a
  player carried to the top of a slope; items on a stopped slope surviving a restart; and
  mining one part of a slope in survival bringing the whole belt down, both shafts back and
  6 belts plus the riding items dropped
- belt arrows on both slopes pointing the way things move, matching the level belts feeding them
- the new belt ponder scene
- chassis from the client: setting the reach with the wrench, switching a side and (sneaking)
  the opposite side with an empty hand, and a new chassis copying its neighbour; a piston
  sliding a 5-wide door held by one column of chassis out and back, leaving the floor, a block
  past the reach and a block on a switched-off side behind; a pulley platform and a gantry
  build held by a chassis; sticky sides turning with a bearing's build; the server killed
  while the door was moving, which then finished its move with every setting kept; the recipe
  (in a crafter) and the ponder scene

## Changelog

- **0.17.0**: **Chassis**: a frame block for pistons, pulleys and gantries. Its sticky sides
  take along up to 8 blocks in a row, so doors, lifts and moving rooms need no glue. Switch
  sides with an empty hand, set the reach with the wrench. Guide entry and ponder scene.
- **0.16.0**: **Belts between shafts**: right-click two shafts with Conveyor Belts to connect
  a belt up to 20 blocks long, level or at 45°, with pulleys where the shafts were. Breaking
  any part takes it all down and gives the belts back. New belt ponder scene and guide entry.
  Fixed a thin see-through line along the bottom of belts laid block by block.
- **0.15.0**: **Mechanical Arm** moves items between up to 16 marked blocks, with a jointed
  arm that reaches for each one. **Item Vault** is storage that joins into one big store.
  Guide entries and ponder scenes for both. The wrench readout now waits a moment so it
  doesn't hide other action-bar messages.
- **0.14.0**: **Mechanical Piston** (with **Extension Poles**), **Rope Pulley** and
  **Gantry Shaft / Carriage** move builds in straight lines, with riders. **Super Glue**
  sticks blocks together for them. Guide entries and ponder scenes for all of them.
- **0.13.1**: fixed the still parts of machines bobbing up and down in ponder scenes (the
  hand crank's base, the drill, clutch, gearshift, gauges, bearings and others: only the
  turning parts should move). Machines in the world and on bearings and carts now use the
  same check, so they can't run into it either.
- **0.13.0**: **Ponder scenes**: an animated 3D scene for every machine, played in front
  of you and seen only by you, with captions, highlights and chat buttons (next step,
  replay, close, other machines). The new **Kinetic Guide** opens them: right-click a
  machine with it, or anywhere else for a menu of machines. It's also a book with a page
  per item. New players get one, and it crafts from a book and a cogwheel. **Fixed
  crafting**: no recipe that takes this plugin's own items worked (gearbox, large
  cogwheel, mill, bearings, drills and the rest were blocked); they all craft now.
- **0.12.0**: **Tunnel bores**: drills, saws and harvesters work on bearing builds, and a cart
  with a drilling bearing stops and bores until the face ahead is clear. **Mechanical
  Harvester** for carts and bearings. Chests and barrels ride on bearings and carts with their
  contents, and catch what the tools dig up.

- **0.11.0**: **Deployer**: uses the item it holds on the block in front (places, plants,
  bone-meals, tills, strips, buckets, shears, milks, feeds, and works on depot items), or in
  punch mode mines and fights with it.
- **0.10.0**: **Mechanical Mixer** and **Basin**: mix anything a shapeless crafting recipe
  makes (dyes, concrete powder, books...), plus mud and clay with a water bucket. Funnels
  can take finished items out of a basin.
- **0.9.0**: minecarts carry machines: windmill bearings keep turning their sails, mechanical
  bearings turn with the cart's wheels, and drills and saws mine and cut what the cart runs
  into (the cart waits while they work). Unloading puts them back still assembled.
- **0.8.0**: water wheels (small and large) can lie flat: place them on the ground, or turn
  them with the wrench. A flat wheel turns from a current running past one side. The large
  wheel also feels water just outside its rim. Wheels whose water cancels out now say so.
- **0.7.0**: **Minecart contraptions** with the new **Cart Assembler**. Fixed belt arrows
  pointing backwards. Fixed flickering, see-through faces on cogwheels, the large cogwheel,
  water wheels, crushing wheels, belts, the drill, press, hand crank and saw (the round parts
  are now drawn as clean discs). The saw blade is round now.
- **0.6.0**: **Crushing Wheels** and the **Large Water Wheel**. Placement helpers for shaft
  lines (click the side of a shaft to continue the line), belts (click the top or end to
  extend it) and crushing wheel pairs. Sneak to place without helpers.
- **0.5.0**: new **Mechanical Saw** (fells whole trees, cuts crops; facing up it saws logs
  into planks), **Funnel** (moves items in or out of chests and machines with no power),
  **Clutch** and **Gearshift** (redstone control), and **Speedometer** / **Stressometer**
  gauges.
- **0.4.0**: windmills are built from real blocks: a **Windmill Bearing** turns the sails
  (new **Sail** block, or wool) and anything else built on its front, as one structure.
  New **Mechanical Bearing** does the same from shaft power. Sails can be dyed. Placing a
  cogwheel against a large cogwheel puts it where they mesh, and sails placed against a
  sail extend the blade. Old windmills keep working as bearings but need sails built on them.
- **0.3.0**: the Power Press works: put it above the new **Depot**, or above a belt (belts
  are now half a block tall so the press reaches them), and it presses the whole stack in one
  stroke without pressing its own output again. Machines drop properly when broken by any
  means, and pistons, explosions and fire can't break or move them. Old full-height belts
  convert on their own.
- **0.2.1**: fixed one click placing two machines (and wrench turns or crank turns counting
  twice).
- **0.2.0**: the resource pack is served on the game port (no extra port to open), fixed
  the pack link for 26.4 clients (it was broken, so players saw no textures), pack
  diagnostics in the console, and `/kinetic menu` for creative players.
- **0.1.0**: first version.

## Ideas for next

Steam engine, ploughs and deployers on carts, filters for
the arm (only move certain items), and ponder captions that stay readable from
any angle.

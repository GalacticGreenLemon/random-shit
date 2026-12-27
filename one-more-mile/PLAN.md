# One More Mile: game plan

A Roblox game. Working title; nobody has checked yet whether the name is taken.

**In one line:** drive out with your own car, load up on crates, and decide every mile whether
to turn back or go one more. Your crates only count if you get them home.

**Status (27 December 2026):** idea agreed, nothing built. The user asked for the points under
"What the game must have" and picked this idea. Everything else here is a proposal, and every
number is a starting guess to change after playtesting.

---

## 1. What the game must have

From the user:

- Very gamified and straightforward. Some difficulty is fine, complicated is not. (Their last
  project was a Create-style Minecraft plugin: fun for them, too complicated for most people.)
- Fun progression.
- Good stakes.
- Bragging: people like to look cool around other people.
- Randomness, like crates, that **matters to the progression**.

If a feature doesn't help one of these, leave it out.

## 2. The competition, and how this is different

| Game | What it does | What we do differently |
| --- | --- | --- |
| [Build a Car to Go Far](https://www.roblox.com/games/94998162120172/Build-a-Car-to-Go-Far) | **The closest one.** Build a car, drive as far as you can, earn coins for distance, get better engines from crates. | There, a run ends when you flip or run out of fuel, and you collect your earnings anyway. Here you have to **get home**, or you lose the haul. |
| [A Dusty Trip](https://sportskeeda.com/roblox-news/a-dusty-trip-guide) | Assemble a car from scattered parts and survive a long desert drive. | No assembling or survival meters. Runs are short, and what you win is permanent. |

One search for a Roblox game where you haul loot home by car and can lose it found no direct
match. That isn't proof there isn't one, so play the first game above for half an hour and
search Roblox itself before building much.

**The three things that make this its own game. Don't cut them:**

1. The trip **back**. Turning round is the main decision.
2. Wrecked crates **spill onto a shared road**, where anyone can grab them.
3. Crates are opened **in front of everybody**.

## 3. A run (3-6 minutes)

1. **Garage.** Pick parts for 5 slots. Press go.
2. **Drive out.** There's a big sign every mile, with a crate for you next to it. Each mile's
   crate is a bit better than the last.
3. **Decide, every mile.** More crates make you heavier: slower, thirstier, harder to steer.
   When the trailer is full, you can swap a worse crate for a better one, so going on always
   tempts you.
4. **Turn round and drive home** past everyone heading out.
5. **Home safe:** the crates are yours. Open them on the big machine in the hub.
6. **Wrecked or out of fuel:** your crates spill on the road for 60 seconds and you go back to
   the garage. You keep your car and all your parts.

### Rules that keep it fair

- You can only lose the crates from this run. Never the car, parts or anything already home.
- Each player gets their own crate at each sign, so nobody can take them all first.
- Whoever gets a spilled crate home owns it.
- Cars don't collide with other players' cars at first. Otherwise ramming people for their
  crates becomes the whole game.
- Friends can ride along.

## 4. The car: 5 slots, no free building

| Slot | Does | The catch |
| --- | --- | --- |
| Engine | Speed and pulling power | Big ones drink fuel |
| Wheels | Grip, and handling rough ground | Grippy ones are slower |
| Body | How much damage you can take, tank size | Tough ones are heavy |
| Gadget | One button: boost, jump, repair, crate magnet | One at a time, with a cooldown |
| Trailer | How many crates fit (starts at 3) | Big ones are hard to turn |

The player sees four bars: **Speed, Grip, Toughness, Range**. A beginner makes the bars longer.
A good player builds for a particular road.

Parts must look different on the car. That is half of the bragging.

## 5. Crates

Crates are the main way to get parts, so they are the progression.

- Rarities to start with: Common 60%, Uncommon 25%, Rare 10%, Epic 4%, Legendary 1%. Better
  zones shift the odds and add their own parts.
- **No duds:** three copies of a part merge into a stronger one (up to 5 stars).
- **Bad luck protection:** at least a Rare in every 10 crates.
- **Quirks:** each part rolls one small twist, so two copies aren't the same. When merging, you
  choose which quirk to keep. Start with about six, for example:
  - faster when damaged
  - uses less fuel with a full trailer
  - stronger for 10 seconds after a pickup
  - better grip on the way home
- Show the odds in the game, always.

## 6. The road

A "mile" is 1,000 studs, about 12 seconds at 80 studs a second. Twelve miles out and back at
that speed is 5 minutes.

| Zone | Miles | Main danger | What gets you through |
| --- | --- | --- | --- |
| Desert | 1-4 | Rocks, soft sand | Anything; this teaches the game |
| Storm | 5-8 | Side wind, lightning, wet road | Grip |
| Lava | 9-12 | Gaps, heat that wears you down | Toughness, a jump gadget |

Add more zones after launch. A new zone is a new reason to come back.

Rough targets: first crate opened within 3 minutes of joining, and first trip into the second
zone after about 5 runs.

## 7. Bragging

- **The hub:** everyone's current car is parked where everyone can see it.
- **The crate machine:** big, loud and slow, and the whole server sees what comes out. Epic and
  Legendary get a server-wide message.
- **Your flag** stands at your furthest mile *that you got home from*, with your name on it.
  Other players drive past it.
- **Titles over your head** for hard things: "Mile 12", "Hauled 10", "Home on 1 HP".
- **Leaderboards:** furthest mile brought home, and best single haul this week.

## 8. Money

- **Sell:** paint, trails, horns, crate-machine effects, extra garage slots, a private server.
- **Don't sell:** crates, currency that buys crates, luck, or saving your crates after a wreck.
  It would kill the stakes, and paid randomness brings extra rules.
- Roblox's rules for [paid random items](https://create.roblox.com/docs/production/monetization/paid-random-items)
  also cover crates bought with a currency that can be bought with Robux: show exact odds for
  every item before purchase, and block or replace them for players where
  `ArePaidRandomItemsRestricted` is true. Crates that are only earned by playing don't need
  this. Read that page again before selling anything.

## 9. Build order

Each step has a question it must pass. **Don't start the next step until it does.**

1. **Is driving fun?** One plain box car with a trailer, 3 miles of road, one crate to bring
   home. No menus, saving or rewards. Test on a phone as well as a PC.
   *Pass: you want to go again with nothing to win.*
2. **Are the stakes fun?** Damage, fuel, crates that weigh you down, wrecks that spill, getting
   home. Two or more players on one road.
   *Pass: someone says "I should have turned back".*
3. **Is getting better fun?** The 5 slots, about 20 parts (4 per slot), crates, merging, quirks,
   saving.
   *Pass: testers play 5 runs without being asked.*
4. **Do people show off?** The hub, crate machine, flags, titles, leaderboards.
   *Pass: people stop to watch a crate open.*
5. **Release test:** zones 2 and 3, sounds, a 30-second tutorial, cosmetics, public launch.

Leave out until after launch: trading, clans, player-versus-player, daily quests, pets, free
building, more than three zones.

## 10. Technical notes

- **Files:** [Rojo](https://create.roblox.com/docs/projects/rojo) keeps scripts as normal files
  that sync into Studio, so Claude can write them and git can track them. Suggested layout:

  ```
  one-more-mile/
    default.project.json
    src/server/   runs, crates, saving, checks
    src/client/   driving controls, screens, effects
    src/shared/   Parts, Crates, Zones, Quirks (tables of numbers)
  ```

- **Numbers live in tables** in `src/shared`, so balancing never means editing logic.
- **The server decides everything that matters:** what's in a crate, whether you were at the
  sign, whether you got home. Never trust the player's game for any of it.
- **Driving:** the driver's own device normally runs the car's physics so it feels instant.
  Cheaters can abuse that ([Roblox's docs](https://create.roblox.com/docs/scripting/security/network-ownership)
  say so), so the server should check that distance and speed are possible for that car. Give
  ownership to the driver when they sit down, or a passenger who sat first can end up with it.
- **Check first:** Roblox has a newer "server authority" mode that may solve cheating better.
  Its own pages disagreed on whether it's still in beta.
- **Crate weight is a number, not real mass.** It changes speed, fuel use and steering. Real
  stacked physics crates would flip cars at random.
- **Car handling:** try a ready-made Roblox car template before writing one.
- **Long road:** turn on instance streaming so phones only load what's nearby.
- **Saving:** use an established library that stops the same save being open on two servers
  (ProfileStore is a common one), because losing someone's Legendary is unforgivable.

## 11. Open questions

1. Is driving back fun, or a chore? If it drags, add a tow truck at each zone that takes you
   home for one crate in three. Decide in step 2.
2. How bad should a wreck feel? If testers quit over it, let them keep one crate.
3. What's the look? Low-poly and colourful is the cheapest to make and runs well on phones.
4. The name.

## 12. Working with Claude on this

- Claude can write the scripts, tables and Rojo files, but **can't run Roblox Studio**. The user
  playtests and reports back; screenshots, recordings and Output window errors all help.
- The user likes short ranked options with a recommendation, a casual tone, and a report at the
  end of each round: what's new, how to try it, what wasn't tested.
- This repo also holds unrelated projects. Keep everything for this game in `one-more-mile/`.

**First message for the new chat:**

> Read `one-more-mile/PLAN.md`. Start step 1 only: set up the Rojo project and make a plain car
> with a trailer, 3 miles of road and one crate to bring home. Then tell me step by step how to
> open it in Roblox Studio and what to test.

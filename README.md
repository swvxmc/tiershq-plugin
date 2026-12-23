# TierNation PvP

Paper plugin for Minecraft 1.21.11 (Java 21). Website tiers in game, ranked 1v1s with a drop start, bots and drills.

## Install
1. Put `TierNationPvP-2.1.0.jar` in the server's `plugins` folder and restart (don't use /reload).
2. Keep `online-mode=true` in `server.properties`. Ranked stays off on cracked servers.
3. Use a server of its own: everyone who joins is sent to the PvP lobby with a cleared inventory.
4. In game, as an operator: `/tier allow <player>` for each member who should show their website tier.

## Players
| Command | What it does |
|---|---|
| `/play`, `/play sword`, `/play axe casual` | Menu, ranked queue, casual queue |
| `/duel <player> <kit>`, `/accept` | Private unrated match |
| `/train` | Sword bot, aim, crits, tracking, mace smash, totem refill (Easy, Medium, Hard) |
| `/stats [player]`, `/top [kit]` | Ratings and leaderboard |
| `/spectate <player>`, `/leave` | Watch, or leave anything |

## Staff (permission `tiernation.admin`, operators by default)
| Command | What it does |
|---|---|
| `/tier allow`, `remove`, `list`, `reload` | Who shows their website tier |
| `/tnkit load <kit>`, then `/tnkit save <kit>` | Edit a kit from your own inventory; `reset` undoes it |

## How it works
- Tiers are read from `/api/mod/players` on the website every minute and matched by account id. Nothing is ever written to the website. If the site is down, the last known tiers stay.
- The website tier sets a member's starting Elo in each kit. After the first match only results count.
- Placements: the first 5 ranked matches count double. The same two players can change Elo 5 times an hour per kit.
- Best of three. Leaving a ranked match counts as a loss.
- Only blocks placed during a round can be broken, and the map is restored between rounds.
- Ratings live in `plugins/TierNationPvP/players.json`. Back that file up.

## Build and check
`gradle build` makes the jar. `src/test/java/za/tiernation/pvp/Checks.java` has the logic tests; `Preview.java` draws the arenas.

## New in 2.0
- `/ffa` free for all in Sword, Axe, Mace and Spear Mace. `/bot` full matches against bots (Easy to Expert).
- New drills in `/train`: stun slam, shield break, lunge, hotbar and quick heal.
- `/role <player> <owner|admin|staff|tester|media|booster|vip|none>` gives a rank badge. Ranks listed under `trims` in config.yml may use `/trims`.
- `/kits` lets players keep their own layout for every kit.

## New in 2.3
- `/fly` in spawn. Spawn ground has gentle bumps and beach dunes.
- Pearl catches need the pearl at least 4 blocks away, keep its momentum, and put pearls and wind charges on their normal cooldowns.
- Leaderboards, Bot Fights and Training are NPCs in spawn; the leaderboards have their own menu with a podium.

## New in 2.2
- Catching your pearl with a wind charge teleports you to the pearl, mid-air.
- Spawn is bigger: a wider island with a second ring of houses, more stalls and palms, and longer piers.

## New in 2.1
- No texture pack: rank badges and tiers are plain coloured text, tiers with their gamemode icon.
- Spawn is a harbour town on an island, with piers, two ships, market stalls, houses and palms.
- The drop: the glass floor flashes, shatters from the middle out, and dust bursts where you land.
- PROMOTED, DEMOTED and PLACED in the style of the reference video; round and match titles to match.
- Stun slam bot (Spear Mace): a Lunge Mace Bot with a shield. Streak counter, F to reset.
- Pearl catching: a wind charge thrown along the same line as your pearl within half a second finds it. One catch per pearl.

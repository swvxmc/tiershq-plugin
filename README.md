# TierNation PvP

Paper plugin for Minecraft 1.21.11 (Java 21). Website tiers in game, ranked 1v1s with a drop start, bots and drills.

## Install
1. Put `TierNationPvP-2.0.0.jar` in the server's `plugins` folder and restart (don't use /reload).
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
- The texture pack is drawn by `pack/build.py` and sent over the Minecraft port itself. Players who decline see plain text.

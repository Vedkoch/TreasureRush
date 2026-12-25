# TreasureRush

Paper 1.21+ plugin (Java 21). Interactive treasure hunts: progressive clues, weighted loot, tiers,
leaderboard, scheduling, optional compass tracking.

## Build
    gradle build            # or: gradle wrapper && ./gradlew build
Jar: build/libs/TreasureRush-1.0.0.jar -> drop into plugins/

## Commands
| Command | Permission | Description |
|---|---|---|
| /treasure start [tier\|random] [world\|random] [count] | treasurerush.admin | Start an event |
| /treasure force [..same args..] | treasurerush.admin | Replace a running event |
| /treasure stop | treasurerush.admin | Cancel event, restore blocks (no rewards) |
| /treasure reload | treasurerush.admin | Reload config.yml |
| /treasure locate | admin: exact coords / player: toggle compass | `locate compass` = admin compass |
| /treasure status | treasurerush.status | Clues so far, time left, leaderboard |

## Design notes
- Anti-duplication: the chest has no inventory. Opening it cancels the vanilla interaction and runs a
  single atomic claim (AtomicBoolean CAS), then pays loot directly and removes the chest.
- Chunk safety: <= 1 chunk per attempt, async; `search.require-generated-chunks: true` never generates terrain.
  No chunk tickets are kept; particles/holograms only run when the chunk is loaded and a player is near.
- Disconnects: scores are keyed by UUID; rewards for offline winners are queued in pending.yml and
  delivered on join; compass tracking is dropped on quit.
- Crash safety: placed chests are recorded in active.yml and restored on next startup.
- Rewards: per-tier discovery/claim commands, weighted loot (items and/or console commands),
  and placement rewards (leaderboard.rewards). Placeholders: {player} {uuid} {tier} {world} {x} {y} {z} {place}.
- Nether: random search is skipped; use `fixed-locations` there.

# Fight Energy and Actions Bugfix Design

## Overview

In Versus_Style Matches a Fighter brings one Energy_Pool into the Match, and `CombatEngine.resetRound` carries whatever is left into the next round without adding anything. A player who spends the pool in round 1 starts round 2 with 0 energy, and `FighterRules.startAttack` and `FighterRules.startBlock` then refuse every punch, kick, special and block for the rest of the Match. Sudden death has no timer and releases no energy, so two Fighters who cannot afford an attack stand still forever. There is also no dash control: the only dash is Lunara's special, which always moves toward the opponent.

The fix has four parts, all in the pure `core` Combat_Engine except for the input wiring:

1. **Per-round energy allocation.** The starting pool is split into equal round shares over the regular rounds (2 × `roundsToWin` − 1). Round 1 gets one share plus the remainder, each later regular round or sudden-death round releases the next unreleased share, and unspent energy carries forward. Energy still never rises inside a round.
2. **A sudden-death exit.** When sudden death is in progress, no attack is in progress and neither Fighter can afford any attack, the engine ends the round: more health wins, then the most recent hit in the Match, otherwise the Match ends as a draw. `MatchResult` gets a sealed `MatchOutcome` so a draw is representable.
3. **A general dash.** A new `Action.Dash(dir)` moves the Fighter a configured distance over a configured number of ticks, in either direction, for a configured energy cost. The client produces it from a double push of the analog stick or a double press of a move key within a configured window, through one shared gesture rule in `core`.
4. **Online play.** The protocol gains dash inputs and a draw outcome. The server's authoritative engine applies the same rules, and it reports the remaining pool (round energy plus unreleased shares) at the end.

Campaign Stages (Mode 4) keep a single pool and no dash. The computer opponent does not dash. The Campaign_Style keypad gets no dash.

## Glossary

- **Bug_Condition (C)**: The set of Match inputs on which the unfixed engine misbehaves: a starting pool large enough to be split into non-zero round shares, a sudden-death round that reaches a state where neither Fighter can attack, or a dash request.
- **Property (P)**: The required behavior for inputs in C: round energy follows the per-round allocation, sudden death always ends, and a dash request is performed or refused by the dash rules.
- **Preservation**: Behavior for inputs outside C, and every rule in bugfix.md section 3, which must stay as it is today.
- **F / F'**: The unfixed and fixed Combat_Engine (`CombatEngine.step` with `FighterRules`).
- **Starting pool**: The Energy_Pool in `FighterInit.energy`. Kept in `FighterState.startEnergy`.
- **Regular rounds**: 2 × `CombatTable.roundsToWin` − 1. With `roundsToWin = 2` in `combat.json` this is 3.
- **Round share**: starting pool / regular rounds, rounded down. New field `FighterState.roundShare`.
- **Unreleased shares**: The count of round shares no round has received yet. New field `FighterState.unreleasedShares`.
- **Round energy**: `FighterState.energy`, the energy spendable in the current round. The HUD already shows this value.
- **Remaining pool**: round energy + unreleased shares × round share. New property `FighterState.remainingPool`. This is what `MatchResult` reports and what a Tournament carries forward.
- **Stuck sudden death**: Phase is `SUDDEN_DEATH`, neither Fighter has an attack in progress, and neither Fighter can afford any of its attacks.
- **`DashDef`**: New `combat.json` block with `distance`, `durationTicks`, `energyCost` and `doubleTapWindowTicks`.
- **`DashPhase`**: A dash in progress: direction and ticks elapsed. New field `FighterState.dash`.
- **`DashGesture`**: New pure rule in `core` that turns move presses stamped with a tick number into `Action.Dash`. Touch and keyboard both use it.
- **`MatchOutcome`**: New sealed type, `Won(side)` or `Draw`, replacing `MatchResult.winner: Side`.

## Bug Details

### Bug Condition

The bug has three triggers in the unfixed engine.

- **Energy.** `resetRound` (`core/src/main/kotlin/com/kingmoth/core/combat/CombatEngine.kt`, lines 327 to 368) copies `energy` unchanged into the next round. `startFighter` gives round 1 the whole pool. Any Fighter whose pool would produce a non-zero round share therefore gets a different energy timeline from the one required: too much in round 1 and nothing in round 2, round 3 or sudden death.
- **Stuck sudden death.** `endRoundIfDone` (lines 263 to 278) ends sudden death only on a KO. When `roundTicksLeft` is null and nobody can attack, no condition can ever become true.
- **Dash.** `Action` has no dash and `VersusControls` drops move presses (it only repeats held moves), so a double push or double press only walks.

**Formal Specification:**
```
FUNCTION isBugCondition(X)
  INPUT: X = (initA: FighterInit, initB: FighterInit,
              ticks: List<Map<Side, List<Action>>>,
              presses: List<(control: ControlAction, press: Press, tick: Long)>)
  OUTPUT: boolean

  rounds := 2 * table.roundsToWin - 1

  energyBug := EXISTS init IN {initA, initB} : init.energy / rounds > 0

  stuckBug  := EXISTS state IN run(F, initA, initB, ticks) :
                 state.phase = SUDDEN_DEATH
                 AND state.a.action = null AND state.b.action = null
                 AND NOT canAffordAnyAttack(state.a)
                 AND NOT canAffordAnyAttack(state.b)

  dashBug   := EXISTS i < j IN presses :
                 presses[i].press = DOWN AND presses[j].press = DOWN
                 AND presses[i].control = presses[j].control
                 AND presses[i].control IN {MOVE_LEFT, MOVE_RIGHT}
                 AND presses[j].tick - presses[i].tick <= table.dash.doubleTapWindowTicks
                 AND no DOWN press of a move control lies strictly between i and j

  RETURN energyBug OR stuckBug OR dashBug
END FUNCTION

FUNCTION canAffordAnyAttack(f)
  RETURN f.energy > 0 AND EXISTS kind IN {PUNCH, KICK, COMBO} :
           f.energy >= moves.def(f, kind).energyCost
END FUNCTION
```

`energyBug` covers every Match where the pool is at least the number of regular rounds, including Matches where round 1 itself must change (round 1 now receives one share plus the remainder, not the whole pool). Pools smaller than the number of regular rounds have a round share of 0, so round 1 receives the whole pool and nothing is released later, which is exactly today's behavior.

### Examples

Values use the bundled `combat.json`: punch costs 2, kick 4, combo 8, block 2, `roundsToWin = 2` (3 regular rounds), 60-second rounds, `startGap = 100` and punch reach 48.

- **Round 2 at zero (1.1, 1.2).** Pool 30. A presses punch every tick of round 1 from the start positions, so every punch misses. A has health 100 and B has 50, so A wins on time. Unfixed: round 1 allows 15 punches, A starts round 2 with 0 energy, and every later punch, kick, special and block shows "NO ENERGY". Fixed: round 1 has 10 energy (share 10 + remainder 0), so 5 punches start. Round 2 starts with 0 + 10 = 10 and punches work again.
- **Remainder to round 1 (2.1).** Pool 20. Round share 6, remainder 2. Round 1 energy is 8 and two shares (12) stay unreleased. If A spends 3 in round 1, round 2 starts with 5 + 6 = 11. `remainingPool` at any point is never above 20.
- **Sudden death refill (1.3, 2.3).** Pool 30, equal health, nobody hits in round 1, and A spends 4 of its 10. Unfixed: sudden death starts with A at 26 (the whole unspent pool). Fixed: sudden death starts with 6 + 10 = 16. If A then wins sudden death and round 2 starts, round 2 gets the last share. Round 3 gets only leftover energy.
- **Stuck sudden death (1.4, 2.6).** Pools 0 and 0, equal health, no inputs. Round 1 times out with a tie and sudden death starts. Unfixed: the Match stays in `SUDDEN_DEATH` forever. Fixed: on the first sudden-death tick the engine sees that neither Fighter can attack, no hit has landed in the Match, and ends the Match as `MatchOutcome.Draw`.
- **Stuck sudden death with a last hit (2.6).** Same as above, but B landed a blocked punch in round 1 and the health totals are equal at the stuck tick. Fixed: B wins the round.
- **Dash away (1.5, 2.9).** The player pushes the stick left (away from the opponent), lets it return to center, and pushes left again 5 ticks later. Unfixed: the Fighter walks 2 px per tick. Fixed: the Fighter dashes 48 px left over 8 ticks and pays the dash cost once.
- **Dash refused for energy (2.12).** Round energy 1, dash cost 2. Fixed: no dash, energy stays 1, "NO ENERGY" shows for 30 ticks, and the Fighter walks at 2 px per tick because the stick is still held.
- **Dash refused while busy (2.13).** A double press during a punch's recovery. Fixed: no dash, no energy spent, no "NO ENERGY".
- **Edge: pool smaller than the rounds.** Pool 2. Round share 0, remainder 2. Round 1 gets 2, later rounds get only leftovers. Identical to the unfixed engine.

## Expected Behavior

### Preservation Requirements

**Unchanged Behaviors:**
- Attack and block costs come from the combat table and are deducted exactly once per action. At 0 energy every action is refused with the indicator for `insufficientEnergyIndicatorTicks` (30 ticks, 1 second), even an action priced at 0 (3.1, 3.2).
- Energy never rises during a round. It changes only at the start of a round (3.3).
- Walking, jumping (stick up, `DPAD_UP` or `W`) and crouching (stick down, `DPAD_DOWN` or `X`) work at any energy, including 0 (3.4).
- Holding the stick or a move key, or a single push, walks at `moveSpeedPerTick` and never dashes (3.5).
- Lunara's Lunar Drift special keeps its own dash toward the opponent during startup at 4 px per tick, at the special's cost (3.6).
- Round resets restore positions, facing, round-start health, and clear attacks, blocks, jumps, crouches, buffered attacks and the indicator (3.7).
- KO, time-up with unequal health, and time-up with equal health keep awarding the round, awarding it to the higher health, or starting sudden death (3.8). Sudden death in which a Fighter can still attack, or an attack is in progress, ends only on a KO (3.9).
- The Match ends when a Fighter reaches `roundsToWin` (3.10).
- Attack presses while busy or airborne are buffered for `inputBufferTicks` and start when free if the round energy allows (3.11).
- The computer opponent obeys the same energy rules, including the per-round allocation, and does not dash (3.12).
- Campaign Stages use one pool for the whole Stage, with no per-round split and no dash, jump or crouch. The keypad has no dash (3.13).
- A Tournament winner carries the remaining pool from its `MatchResult` unchanged (3.14).
- A Fighter with 0 health cannot enter a Match (3.15).
- The same inputs and seed produce the same states tick for tick (3.16).

**Scope:**
All inputs where `isBugCondition` is false must produce the same Match as today. This includes:
- Matches where both starting pools are below the number of regular rounds, with no dash request and no stuck sudden death.
- Every Campaign Stage: `StageEngine` gets no energy split, and it drops `Action.Dash` the same way it drops jump and crouch.
- Every input sequence for walking, jumping, crouching, attacking, blocking and buffering inside a round, judged against the round energy the Fighter holds.
- Keypad input in Stages.

## Hypothesized Root Cause

The code confirms each cause below. The exploratory tests must still reproduce them on the unfixed code before the fix.

1. **No allocation at round start.** `resetRound` (`CombatEngine.kt` lines 327 to 368) resets position, health and action state and leaves `energy` untouched. Its KDoc says "energy carries over because it never recharges", which implements kingmoth Requirement 7.2. `startFighter` (lines 371 to 393) puts the whole pool into round 1.
2. **Refusal at zero is working as designed.** `FighterRules.startAttack` (lines 127 to 148) and `startBlock` (lines 150 to 163) refuse when `energy < cost || energy == 0`. They are correct. The player sees broken buttons because cause 1 leaves the energy at 0. Jump, walk and crouch are not gated by energy (lines 51 to 60 and `resolveMovement`), which matches the report that only movement works.
3. **No sudden-death exit.** `endRoundIfDone` (lines 263 to 278) finds a winner only from a KO, or from health when `roundTicksLeft == 0`. In sudden death `roundTicksLeft` is null, so with no affordable attack nothing can change health.
4. **`MatchResult.winner` cannot express a draw.** `MatchResult.winner` (line 85) is a non-null `Side`, so the engine has no way to end a Match without a winner. Its consumers (`VersusFrame.winner`, `PixelFightView.onMatchEnd`, `PracticeEvent.Ended`, `MatchHost.end`, `HostedResult`, `RatingStore.recordResult`, `ServerMsg.MatchEnded.youWon`) all assume a winner.
5. **No dash action or gesture.** `Action` (`Combat.kt` lines 41 to 66) has no dash. `VersusControls.drain` (`pixel-ui/.../VersusControls.kt` lines 73 to 79) discards move presses and keeps only held moves, so a double push cannot be told apart from holding. `SpecialMoves.dashStep` covers only the Lunar Drift special.
6. **No keyboard path on the client.** `InputMapping.fromKeyboard` exists and Property 21 tests it, but `PixelFightView` has no `onKeyDown` or `onKeyUp`. Keyboard keys do nothing in a Match today, so 2.10 and the keyboard half of 3.4 need the key events routed into `VersusControls`.

## Correctness Properties

Property 1: Bug Condition - Per-round energy allocation

_For any_ pair of starting pools and any input sequence where `energyBug` holds, the fixed engine SHALL start round 1 with round energy `share + pool mod rounds` and `rounds − 1` unreleased shares. Each later regular round and each sudden-death round SHALL start with the previous round's leftover plus one share while unreleased shares remain, or the leftover alone. Each share SHALL be released at most once. `0 ≤ energy` and `remainingPool ≤ startEnergy` SHALL hold on every tick. Any action whose cost the round energy covers in round 2 or later SHALL be performed and charged exactly once. `MatchResult.remainingEnergyA/B` SHALL equal each Fighter's `remainingPool` at the end.

**Validates: Requirements 2.1, 2.2, 2.3, 2.4, 2.5, 2.7, 2.8**

Property 2: Preservation - Matches and Stages outside the bug condition

_For any_ input where `isBugCondition` is false (both pools below the number of regular rounds, no dash request, no stuck sudden death), the fixed engine SHALL produce the same sequence of Match states as the original engine on every field the original has. For any input at all, the fixed engine SHALL keep the bugfix.md section 3 rules: costs charged once from the combat table, refusal with a 30-tick indicator below cost or at 0, no energy gain inside a round, walk, jump and crouch at any energy, a single push or hold never dashes, the Lunar Drift special unchanged, round resets, round outcome rules, KO-only sudden death while an attack is affordable or in progress, Match end at `roundsToWin`, attack buffering, and the 0-health entry check. For any Campaign Stage input, `StageEngine` SHALL produce the same states as before, with `Action.Dash` ignored and a single pool.

**Validates: Requirements 3.1, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8, 3.9, 3.10, 3.11, 3.12, 3.13, 3.14, 3.15, 3.16**

Property 3: Bug Condition - Sudden death always ends

_For any_ input sequence where `stuckBug` holds, the fixed engine SHALL end the sudden-death round on the first stuck tick. The round SHALL go to the Fighter with more health. With equal health it SHALL go to the Fighter whose most recent hit in the Match landed on a later tick. With no hit in the Match, or with both last hits on the same tick, the Match SHALL end with `MatchOutcome.Draw`, phase `MATCH_END` and no round awarded.

**Validates: Requirements 2.6**

Property 4: Bug Condition - Dash in either direction

_For any_ Fighter state and `Action.Dash(dir)` request, the fixed engine SHALL start a dash in `dir` and deduct `dash.energyCost` exactly once when the Fighter is grounded, not attacking, not blocking, not crouching, not already dashing and has `energy > 0 and energy ≥ dash.energyCost`. The dash SHALL move the Fighter `dash.distance` in total over `dash.durationTicks` ticks, minus any steps cut short by the Arena edges or the opponent under the same limits as walking. When energy is the reason for refusal, the engine SHALL leave energy unchanged, emit `InsufficientEnergy` and set the 30-tick indicator, and a `Move` in the same tick SHALL still walk. When the Fighter is busy (attacking, blocking, crouching or airborne), the engine SHALL refuse silently without changing energy.

**Validates: Requirements 2.11, 2.12, 2.13, 2.14**

Property 5: Bug Condition - Same dash gesture for touch and keyboard

_For any_ sequence of move presses stamped with tick numbers, `DashGesture` SHALL emit `Action.Dash(dir)` exactly when a DOWN press of a move control follows a DOWN press of the same control within `dash.doubleTapWindowTicks`, with no other move press in between. The press after a dash SHALL start a new gesture. The stick and the keyboard SHALL feed the same `DashGesture` through `InputMapping`, so the same press sequence produces the same actions whichever input method produced it.

**Validates: Requirements 2.9, 2.10**

Property 6: Bug Condition - Determinism and dash configuration

_For any_ starting Fighters and input sequence, including dash requests and stuck sudden death, replaying the inputs SHALL give identical states, dashes, round energy, unreleased shares and outcomes. Server `MatchHost` and client `PracticeMatch` use the same `CombatEngine`, so this covers both. _For any_ `combat.json` with the `dash` block missing, or a dash field missing, or `distance`, `durationTicks` or `doubleTapWindowTicks` not positive, or a negative `energyCost`, or `distance` above `arenaWidth`, or a dash no faster than walking (`distance ≤ moveSpeedPerTick × durationTicks`), loading SHALL fail with an error that names the field.

**Validates: Requirements 2.15, 2.16**

## Fix Implementation

### Changes Required

Assuming the root cause analysis is correct:

**File**: `core/src/main/resources/config/combat.json`

**Specific Changes**:
1. **Dash block**: Add `"dash": { "distance": 48, "durationTicks": 8, "energyCost": 2, "doubleTapWindowTicks": 8 }` and raise `"version"` to 2. The user confirmed these balance values: 48 px is a fifth of the 240 px Arena, 8 ticks gives 6 px per tick (three times walking speed, faster than Lunar Drift's 4 px per tick), the cost matches a punch, and 8 ticks is about 267 ms at 30 Hz.

**File**: `core/src/main/kotlin/com/kingmoth/core/config/CombatTable.kt`

**Specific Changes**:
1. **`DashDef`**: New `@Serializable data class DashDef(distance: Int, durationTicks: Int, energyCost: Int, doubleTapWindowTicks: Int)` and a required `dash: DashDef` field on `CombatTable`, with no default, so a missing block fails decoding with the field name.
2. **Validation**: In `problems()`, add positive checks for `dash.distance`, `dash.durationTicks` and `dash.doubleTapWindowTicks`, a non-negative check for `dash.energyCost`, `dash.distance` in `1..arenaWidth`, and `dash.distance > moveSpeedPerTick * dash.durationTicks`. Each problem names its `dash.*` field.
3. **Regular rounds**: Add `public val regularRounds: Int get() = 2 * roundsToWin - 1` with KDoc.

**File**: `core/src/main/kotlin/com/kingmoth/core/combat/RoundEnergy.kt` (new)

**Specific Changes**:
1. **Allocation rules**: A public `object RoundEnergy` with KDoc and pure functions: `share(pool, rounds) = pool / rounds`, `opening(pool, rounds) = share + pool % rounds`, and `release(f: FighterState): FighterState`. `release` adds `roundShare` to `energy` and decrements `unreleasedShares` when it is above 0, and otherwise returns `f` unchanged.

**File**: `core/src/main/kotlin/com/kingmoth/core/combat/Combat.kt`

**Specific Changes**:
1. **`Action.Dash(dir: Dir)`**: New sealed member with KDoc ("Dash in [dir]. Costs energy once").
2. **`DashPhase(dir: Dir, elapsed: Int)`**: New data class.
3. **`MatchOutcome`**: New sealed interface with `data class Won(val side: Side)` and `data object Draw`.
4. **`CombatEvent.RoundEnded`**: Update the KDoc. `winner == null` now means either that sudden death follows or, when followed by `MatchEnded` with `Draw`, that the Match is a draw.
5. **`DashStarted(side, dir)` event**: New `CombatEvent` so the HUD and sounds can react.

**File**: `core/src/main/kotlin/com/kingmoth/core/combat/DashGesture.kt` (new)

**Specific Changes**:
1. **Gesture state**: A public immutable `data class DashGesture(val lastDir: Dir?, val lastTick: Long)` with a `NONE` companion value. Add `fun press(dir: Dir, tick: Long, windowTicks: Int): Pair<DashGesture, Action.Dash?>`. It returns a dash and resets to `NONE` when `dir == lastDir && tick - lastTick <= windowTicks`, and otherwise records `(dir, tick)`. It is pure, and the caller passes the tick.

**File**: `core/src/main/kotlin/com/kingmoth/core/combat/InputMapping.kt`

**Specific Changes**:
1. **Constructor**: Take `dash: DashDef` beside `controls`.
2. **`movePress(gesture, control, tick)`**: Return the next `DashGesture` and an optional `Action.Dash` for `MOVE_LEFT` and `MOVE_RIGHT` DOWN presses, and return the gesture unchanged for other controls. Touch and keyboard both call it, which gives 2.10.
3. **`keyboardControl(key: String): ControlAction?`**: Return the `ControlAction` for a key name, so key events can join the same held and pressed pipeline as touch. `fromKeyboard` stays.

**File**: `core/src/main/kotlin/com/kingmoth/core/combat/CombatEngine.kt`

**Function**: `FighterState`, `MatchResult`, `MatchState`, `startFighter`, `step`, `resolveMovement`, `resolveAttacks`, `endRoundIfDone`, `awardRound`, `resetRound`

**Specific Changes**:
1. **`FighterState` fields**: Add `roundShare: Int = 0`, `unreleasedShares: Int = 0`, `dash: DashPhase? = null`, and `val remainingPool: Int get() = energy + unreleasedShares * roundShare` with KDoc. The defaults keep `StageEngine`, which builds its own `FighterState`, on a single pool with `remainingPool == energy`.
2. **`startFighter`**: Set `energy = RoundEnergy.opening(pool, table.regularRounds)`, `roundShare = RoundEnergy.share(...)`, `unreleasedShares = table.regularRounds - 1`, and `startEnergy = pool`.
3. **`resetRound`**: Apply `RoundEnergy.release` to both Fighters for both `ROUND` and `SUDDEN_DEATH`, clear `dash`, and update the KDoc to describe the allocation.
4. **`MatchState` fields**: Add `lastHitTickA: Long?`, `lastHitTickB: Long?` and `roundWinner: Side?`. `resolveAttacks` sets the attacker's last-hit tick on every `Hit` event, blocked or not, and never on `Absorbed`. `awardRound` sets `roundWinner`, and `resetRound` clears it. `VersusFrame` reads `roundWinner` instead of comparing health, so a round won on the last hit shows the right winner.
5. **`MatchResult`**: Replace `winner: Side` with `outcome: MatchOutcome`. Report `remainingEnergyA/B = a/b.remainingPool`.
6. **`endRoundIfDone`**: Keep the KO and time-up branches first, unchanged. Then, when `phase == SUDDEN_DEATH`, both `action == null`, and `!rules.canAffordAnyAttack(a) && !rules.canAffordAnyAttack(b)`, call `resolveStuck`. It awards the round to the higher health, else to the later of `lastHitTickA` and `lastHitTickB`, else calls `endDraw`.
7. **`endDraw`**: Emit `RoundEnded(null)` and `MatchEnded(MatchResult(MatchOutcome.Draw, …))`, then set phase `MATCH_END`. No round win is added.
8. **`resolveMovement`**: Add a branch ahead of the special dash for `fighter.dash != null`. It steps `DashArc.step(elapsed, table.dash) * dir.sign` through the existing `movedX`. `DashArc.step(i) = distance*(i+1)/duration − distance*i/duration` (integer division) sums to exactly `distance`. A dashing Fighter ignores `Move` that tick. The Lunar Drift branch stays as it is. The two never overlap, because a dash cannot start while attacking and an attack cannot start while dashing.
9. **`step`**: After movement, advance the dash with `rules.advanceDash`, next to `advanceJump`.

**File**: `core/src/main/kotlin/com/kingmoth/core/combat/FighterRules.kt`

**Function**: `applyOne`, `attackOrBuffer`, `applyInputs`, `startBlock`, new `startDash`, `advanceDash` and `canAffordAnyAttack`

**Specific Changes**:
1. **`applyOne`**: Add `is Action.Dash -> startDash(f, action.dir, side, events)`. The `when` stays exhaustive with no `else`. Ignore `Jump` and `CrouchStart` while `f.dash != null`. Held crouch repeats every tick, so it takes effect when the dash ends.
2. **`startDash`**: When the Fighter is airborne, attacking, blocking, crouching or already dashing, return it unchanged with no event. When `energy < dash.energyCost || energy == 0`, emit `InsufficientEnergy` and set `indicatorTicks`. Otherwise deduct the cost once, set `dash = DashPhase(dir, 0)` and emit `DashStarted`.
3. **Busy while dashing**: `attackOrBuffer` treats `dash != null` as busy, so the attack is buffered. The `free` check in `applyInputs` requires `dash == null`. `startBlock` returns early while dashing, and the held block starts when the dash ends.
4. **`advanceDash`**: Increment `elapsed`, and clear `dash` at `durationTicks`.
5. **`canAffordAnyAttack(f)`**: `f.energy > 0 && AttackKind.entries.any { f.energy >= moves.def(f, it).energyCost }`. It uses `moves.def`, so a roster special's cost counts.

**File**: `core/src/main/kotlin/com/kingmoth/core/combat/StageEngine.kt`

**Specific Changes**:
1. **Drop dash in Stages**: Add `is Action.Dash` to the existing Stage input filter (line 169), so Stages never dash and the server's Stage replay ignores a dash in an input log (3.13).

**File**: `core/src/main/kotlin/com/kingmoth/core/combat/ComputerOpponent.kt`

**Specific Changes**:
1. **No new behavior**: The opponent already reads `me.energy`, which is now round energy, so it follows the allocation (3.12). It never emits `Action.Dash`. No code change beyond compiling against the new types.

**File**: `protocol/src/main/kotlin/com/kingmoth/protocol/Api.kt`

**Specific Changes**:
1. **`InputAction`**: Add `DASH_LEFT` (`"dashLeft"`) and `DASH_RIGHT` (`"dashRight"`). They carry no stats or energy.
2. **`ServerMsg.MatchEnded`**: Replace `youWon: Boolean` with `outcome: MatchOutcomeDto`, a new enum of `WON`, `LOST` and `DRAW`. `remainingEnergy` is the remaining pool. No client consumes `ServerMsg` yet, so nothing else breaks.

**File**: `server/src/main/kotlin/com/kingmoth/server/ranked/MatchHost.kt`

**Specific Changes**:
1. **`toAction`**: Map `DASH_LEFT` and `DASH_RIGHT` to `Action.Dash`. The server engine checks and charges the cost itself.
2. **`MAX_INPUTS_PER_TICK`**: Raise it from 3 to 4 (move, dash, jump or crouch, attack) and update the comment.
3. **`HostedResult`**: Make it sealed with `Won(winner, loser, byForfeit, remainingEnergyWinner, remainingEnergyLoser)` and `Draw(playerA, playerB, remainingEnergyA, remainingEnergyB)`. Remaining energy comes from `remainingPool`.
4. **`tick` and `end`**: `end` takes a `MatchOutcome`. A forfeit is always `Won`. A draw sends `MatchEnded(DRAW, …)` to both players.

**File**: `server/src/main/kotlin/com/kingmoth/server/ranked/RankedService.kt` and `RatingStore.kt`

**Specific Changes**:
1. **Draw recording**: Add `RatingStore.recordDraw(a, b)`. It inserts the `matches` row with `winner` NULL (the column is already nullable in `V1__init.sql`), leaves both ratings unchanged, and returns the current ratings. `RankedService` handles each `HostedResult` case with a `when`. The user confirmed that a draw leaves both ratings unchanged, so `RatingFormula` does not change. An Elo draw score of 0.5 was considered and rejected.

**File**: `pixel-ui/src/main/kotlin/com/kingmoth/pixelui/VersusControls.kt`

**Specific Changes**:
1. **Gesture and tick**: Hold a `DashGesture` and a tick counter that `drain()` increments. Every move DOWN press, from the stick (`syncStick`) or from a key, goes through `mapping.movePress`. A resulting `Action.Dash` is queued and emitted in the next `drain()` ahead of the held moves, so a refused dash still walks.
2. **Keyboard**: Add `onKey(keyName: String, press: Press): Boolean`. It maps the key through `mapping.keyboardControl`, keeps a `keysHeld` set that joins `stickHeld` and `pointers` in `drain()`, and records presses the same way as touch.

**File**: `pixel-ui/src/main/kotlin/com/kingmoth/pixelui/PixelFightView.kt`

**Specific Changes**:
1. **Key events**: Override `onKeyDown` and `onKeyUp`. Ignore `event.repeatCount > 0`, so a held key never counts as a double press. Convert `KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")` and forward it to `controls.onKey`. Request focus when the surface is created.
2. **`onMatchEnd`**: Change it to `(MatchOutcome) -> Unit`.

**File**: `pixel-ui/src/main/kotlin/com/kingmoth/pixelui/VersusFrame.kt` and `VersusScene.kt`

**Specific Changes**:
1. **Frame**: Change `winner: Side?` to `outcome: MatchOutcome?` (set at `MATCH_END`), and take `roundWinner` from `MatchState.roundWinner`. `energy` stays the round energy, updated every 33 ms tick (2.8).
2. **Scene**: A side gets the victory pose only for `Won(side)` or `roundWinner == side`. The end banner draws the text "DRAW" for `Draw`. A dashing Fighter uses the existing walk strip, so no new art is needed.

**File**: `feature-modes/src/main/kotlin/com/kingmoth/feature/modes/PracticeViewModel.kt`, `PracticeScreen.kt`, `PracticeMatch.kt`

**Specific Changes**:
1. **Outcome**: `PracticeEvent.Ended(outcome: MatchOutcome)` and `PracticeUiState.Finished(outcome: MatchOutcome, …)`. The screen shows "You win", "The computer wins" or "Draw" from an exhaustive `when`.
2. **Mapping**: Construct `InputMapping(config.controls, config.combat.dash)`.

**File**: `.kiro/specs/kingmoth/requirements.md` and `design.md` (documentation only)

**Specific Changes**:
1. **Spec sync**: Replace the per-Match carry-over wording of kingmoth Requirement 7.2, and the `MatchResult` sketch and Properties 22 and 23, with the per-round allocation, `MatchOutcome` and remaining pool. Then the main spec and the code agree.

## Testing Strategy

### Validation Approach

Testing has two phases. First, tests run on the unfixed code to surface counterexamples. Second, tests check that the fix works and that existing behavior is unchanged. All tests use the real bundled config through `BundledConfig.load()`, the real `CombatEngine`, and Kotest Property with at least 100 iterations. No mocks, fakes or canned data. Time and seeds are passed as values.

Some existing tests encode the old rule that round 1 holds the whole pool and that `MatchResult` reports `energy`: `CombatPropertyTest` Properties 22 and 23, and the energy checks in `MovesPropertyTest`. They are restated against round energy and `remainingPool`. This is the intended rule change, not a regression.

### Exploratory Bug Condition Checking

**Goal**: Surface counterexamples on the unfixed code that confirm or refute root causes 1, 3 and 5. If a test passes unexpectedly, form a new hypothesis before fixing.

**Test Plan**: Write the tests with the existing `core` API only (`CombatEngine.newMatch`, `step`, `Action.Move`, `Action.Attack`), so they compile and run before the fix.

**Test Cases**:
1. **Round 2 at zero**: Pool 30, health 100 against 50, A presses punch every tick through round 1, time runs out, and the break passes. Assert that A's round-2 energy equals one round share (10) and that a punch in round 2 emits `AttackStarted`. Expected to fail on unfixed code with energy 0 and `InsufficientEnergy`.
2. **Round 1 allocation**: Pool 20. Assert the round-1 energy is 8. Expected to fail on unfixed code with 20.
3. **Sudden death refill**: Equal health, pool 30, A spends 4 in round 1 with whiffed punches. Assert the sudden-death energy is 16. Expected to fail on unfixed code with 26.
4. **Stuck sudden death**: Both pools 0, equal health, no inputs for one round, then the break, then `roundBreakTicks + 1` more ticks. Assert `phase == MATCH_END`. Expected to fail on unfixed code, which stays in `SUDDEN_DEATH`.
5. **No dash exists**: A double tap as move inputs (move, nothing for 3 ticks, move, then nothing). Assert the x displacement is at least 48 px (`dash.distance`) within 8 ticks. Expected to fail on unfixed code with about 4 px.

**Expected Counterexamples**:
- Round-2 energy of 0 after a round-1 spend, and `InsufficientEnergy` on every press.
- A Match that stays in `SUDDEN_DEATH` for thousands of ticks.
- Displacement equal to two walking steps.
- Possible causes: no release in `resetRound`, no exit in `endRoundIfDone`, no dash action or gesture.

### Fix Checking

**Goal**: Verify that for all inputs where the bug condition holds, the fixed engine produces the expected behavior.

**Pseudocode:**
```
FOR ALL X WHERE isBugCondition(X) DO
  states := run(F', X.initA, X.initB, X.ticks)
  ASSERT expectedBehavior(X, states)
END FOR

FUNCTION expectedBehavior(X, states)
  rounds := 2 * table.roundsToWin - 1
  FOR EACH side, init:
    share := init.energy / rounds
    ASSERT states[0].f.energy = share + init.energy MOD rounds
    ASSERT states[0].f.unreleasedShares = rounds - 1
  FOR EACH consecutive (prev, next) IN states:
    IF next starts a new ROUND or SUDDEN_DEATH THEN
      expected := leftover(prev.f) + (IF prev.f.unreleasedShares > 0 THEN share ELSE 0)
      ASSERT next.f.energy = expected
      ASSERT next.f.unreleasedShares = max(0, prev.f.unreleasedShares - 1)
    ELSE
      ASSERT next.f.energy <= prev.f.energy          // never rises inside a round
    ASSERT 0 <= next.f.energy AND next.f.remainingPool <= init.energy
  IF any state is a stuck sudden death THEN
    ASSERT the next state ends the round as Property 3 defines
  FOR EACH accepted Action.Dash:
    ASSERT cost charged once, and displacement = dash.distance unless clipped by movedX
  IF result exists THEN
    ASSERT result.remainingEnergyA = last.a.remainingPool
    ASSERT result.remainingEnergyB = last.b.remainingPool
  RETURN true
END FUNCTION
```

### Preservation Checking

**Goal**: Verify that for all inputs where the bug condition does not hold, the fixed engine produces the same result as the original engine.

**Pseudocode:**
```
FOR ALL X WHERE NOT isBugCondition(X) DO
  ASSERT project(run(F, X)) = project(run(F', X))
  // project drops the fields F does not have (roundShare, unreleasedShares, dash,
  // lastHitTick*, roundWinner) and maps MatchResult.winner to MatchOutcome.Won
END FOR
```

**Testing Approach**: Property-based testing fits preservation checking because:
- It generates many input sequences across the domain.
- It catches edge cases that hand-written unit tests miss.
- It gives strong evidence that behavior is unchanged for all inputs outside the bug condition.

The original engine is not kept beside the fixed one. Instead, each preservation property is written and run against the unfixed code first, where it must pass, and it must still pass after the fix. For the energy domain, generators draw pools in `0 until table.regularRounds` and exclude `Action.Dash`, so `isBugCondition` is false.

**Test Plan**: Observe each behavior below on the unfixed code, write it as a property, confirm it passes, and keep it passing after the fix.

**Test Cases**:
1. **Small-pool Matches**: With pools below the number of regular rounds and random non-dash inputs, energy carries over unchanged between rounds, and every existing Property 17 to 23 assertion holds.
2. **Cost and refusal**: For every attack, block and energy level, an affordable action is charged once and an unaffordable action or one at 0 energy is refused with a 30-tick indicator. Stated against the round energy the Fighter holds, so it applies after the fix for all pools.
3. **Movement at any energy**: Walk, jump and crouch work at 0 energy, and a single `Move` press or a held move moves exactly `moveSpeedPerTick` per free tick.
4. **Lunar Drift**: Lunara's special still moves 4 px per tick toward the opponent during startup and costs 8.
5. **Round outcome and Match end**: Properties 19 and 20 still hold. Sudden death with an affordable attack or an attack in progress ends only on a KO.
6. **Stages**: For random Stage input logs, with `Action.Dash` mixed in after the fix, `StageEngine` produces the same states as the same log without the dash, and `CampaignRules.remainingEnergy` still matches the Stage's single pool.
7. **Determinism**: The same inputs give the same states.

### Unit Tests

- `RoundEnergy.share` and `opening` for pools 0, 1, 2, 3, 20, 21 and 30 with the bundled `regularRounds`, and `release` with and without unreleased shares.
- `DashArc.step` sums to `distance` for the bundled dash.
- `startDash` refusal for each busy state (airborne, attacking, blocking, crouching, already dashing), refusal for energy with the indicator, and acceptance with a single charge.
- `resolveStuck` for higher health, equal health with A or B as the last hitter, equal last-hit ticks, and no hit at all.
- `CombatTable.problems()` names `dash.distance`, `dash.durationTicks`, `dash.energyCost` and `dash.doubleTapWindowTicks` for each invalid value, and `ConfigLoader` reports a malformed `combat.json` when the `dash` block or one of its fields is missing.
- `InputAction.DASH_LEFT` and `DASH_RIGHT` serialize as `"dashLeft"` and `"dashRight"` through `KingMothJson`, and `ServerMsg.MatchEnded` round-trips each `MatchOutcomeDto` value. The server's private `toAction` mapping is covered by the ranked integration test below.

### Property-Based Tests

- **Property 1**: Random pools from 0 to 600, random fighters from the real roster, and random input sequences of up to 2000 ticks including attacks, blocks and dashes check the allocation, the bounds, the single release per share and the result energy.
- **Property 2**: The preservation cases above, using small pools, no dash and Stage logs.
- **Property 3**: Random pools that the inputs spend down, equal or unequal health, and random hits drive Matches into sudden death. Whenever a stuck state appears, the engine ends the round on that tick with the specified winner or a draw, and no Match stays in `SUDDEN_DEATH` past a stuck tick.
- **Property 4**: Random Fighter states, positions near the Arena edges and the opponent, random energy around the dash cost, and random dash directions check acceptance, refusal, the single charge, the clipping and that the Fighter never passes through the opponent.
- **Property 5**: Random press sequences with random gaps around `doubleTapWindowTicks` check that `DashGesture` emits a dash exactly when the rule says, and that stick-style and keyboard-style sequences fed through `InputMapping.movePress` give identical action lists.
- **Property 6**: Replaying the same random inputs, including dashes, gives identical states. Random mutations of the real `combat.json` text that remove or break dash fields produce an error naming the field.

### Integration Tests

- **Ranked Match with dash (server)**: Two real accounts on the real Ktor application module in the Ktor test host, against real PostgreSQL. `KINGMOTH_TEST_DATABASE_URL` selects the hosted test instance, and otherwise a local PostgreSQL server binary runs for the test. Both connect over the WebSocket. One sends `dashLeft` and the other `dashRight`. Snapshots show the dash displacement, and `energy` falls by the dash cost once. A `dashLeft` with too little energy produces a snapshot with `insufficientEnergy = true` and no energy change.
- **Ranked draw (server)**: Two accounts with identical real ledger records, so their stats are equal, spend their round energy on whiffed punches from the start gap in round 1, let the round time out, and do the same in sudden death. The Match ends with `MatchEnded(outcome = DRAW)` for both, a `matches` row with `winner` NULL, and unchanged ratings. This test runs for about one round length plus the breaks (about 65 s with the bundled table).
- **Ranked round 2 energy (server)**: After a player spends round-1 energy and the opponent wins round 1 by a KO or on time, the first round-2 snapshot shows `energy` equal to the leftover plus one share, and a punch in round 2 is accepted.
- **Practice on the Pixel 6a**: A real-device check on a physical Pixel 6a. Spend all round-1 energy, confirm that punches and blocks work in round 2, double-push the stick left and right to dash both ways, double-press `A`/`D` and `DPAD_LEFT`/`DPAD_RIGHT` on a connected keyboard to dash, confirm that a held key or a held stick walks without dashing, confirm "NO ENERGY" on a dash at low energy, and confirm that the HUD energy updates at the start of each round.
- **Campaign Stage (Mode 4)**: A full Stage on the device still uses one pool, with no dash, jump or crouch on the keypad. The server's Stage replay of the same input log accepts the completion.

Out of scope here, and needed when Tournament hosting is built: the bracket needs a rule for a drawn Match, because `Bracket` advances exactly one entry.

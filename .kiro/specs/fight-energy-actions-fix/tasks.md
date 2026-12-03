# Implementation Plan

Confirmed decisions: the dash uses distance 48 px, 8 ticks, energy cost 2 and a double-tap window of 8 ticks (about 267 ms), all in the `combat.json` `dash` block and validated at startup. A ranked draw leaves both ratings unchanged and records the Match with no winner, with no `RatingFormula` change. Last hits on the same tick count as no deciding hit, so the Match is a draw.

Project rules for every task: no mocks, fakes, stubs or canned data; tests use the real bundled config through `BundledConfig.load()`, the real `CombatEngine` and `StageEngine`, the real Ktor application module and real PostgreSQL; Kotest Property with at least 100 iterations per property; time and seeds passed as values; `./gradlew check` (tests, ktlint, detekt) passes with no new suppressions.

- [x] 1. Write bug condition exploration test
  - **Property 1: Bug Condition** - Per-round energy allocation and sudden-death exit
  - **CRITICAL**: This test MUST FAIL on unfixed code - failure confirms the bug exists
  - **DO NOT attempt to fix the test or the code when it fails**
  - **NOTE**: This test encodes the expected behavior - it will validate the fix when it passes after implementation
  - **GOAL**: Surface counterexamples that demonstrate the bug exists
  - **Scoped PBT Approach**: The bugs are deterministic, so scope each property to the concrete failing cases from the design's Examples section
  - New file `core/src/test/kotlin/com/kingmoth/core/combat/FightEnergyBugConditionTest.kt`, written only against the existing `core` API (`CombatEngine.newMatch`, `step`, `FighterInit.fresh`, `Action.Move`, `Action.Attack`, `CombatTable.roundsToWin`) so it compiles and runs before the fix
  - Compute `rounds = 2 * table.roundsToWin - 1` inside the test from the loaded table (the helper `CombatTable.regularRounds` does not exist yet)
  - Energy cases (`energyBug`: `init.energy / rounds > 0`):
    - Round 2 at zero: for pools drawn from `rounds * punchCost .. 600`, health 100 against 50, A presses punch every tick of round 1 from the start gap (every punch misses), the round times out and the break passes. Assert A's round-2 energy equals `leftover + pool / rounds` and that a punch in round 2 emits `AttackStarted`, not `InsufficientEnergy`
    - Round 1 allocation: for pools drawn from `rounds .. 600`, assert round-1 energy equals `pool / rounds + pool % rounds` (pool 20 gives 8)
    - Sudden death refill: equal health, pool 30, A spends 4 on whiffed punches in round 1, nobody hits, time runs out. Assert sudden-death energy is `6 + 10 = 16`
  - Stuck sudden death case (`stuckBug`): both pools 0, equal health, no inputs through round 1, the break, and `roundBreakTicks + 1` further ticks. Assert `phase == MATCH_END` and that `MatchEnded` was emitted
  - Assertions follow `expectedBehavior` from the design: opening energy `share + pool mod rounds`, `leftover + share` at each round start while shares remain, energy never rising inside a round, and sudden death ending on the first stuck tick
  - The dash trigger (`dashBug`) is not part of this test: `Action.Dash`, `DashGesture` and `combat.json` `dash` do not exist on unfixed code, so a dash test cannot compile against it. Instead, run a double tap as raw `Action.Move` inputs (move, 3 empty ticks, move) on the unfixed engine and record the observed displacement (two walking steps, 4 px) as the dash counterexample in the test's KDoc. Properties 4 and 5 (tasks 3.12 and 3.13) cover the dash after the API exists
  - Run `./gradlew :core:test --tests "com.kingmoth.core.combat.FightEnergyBugConditionTest"` on UNFIXED code
  - **EXPECTED OUTCOME**: Test FAILS (this is correct - it proves the bug exists)
  - Document the counterexamples in the test KDoc (expected: round-2 energy 0 with `InsufficientEnergy` on every press, round-1 energy equal to the whole pool, sudden-death energy 26, a Match stuck in `SUDDEN_DEATH` for thousands of ticks)
  - If any case passes unexpectedly, stop and form a new root-cause hypothesis before fixing
  - Mark task complete when the test is written, run, and the failure is documented
  - _Requirements: 1.1, 1.2, 1.3, 1.4, 1.5, 2.1, 2.2, 2.3, 2.5, 2.6_

- [x] 2. Write preservation property tests (BEFORE implementing fix)
  - **Property 2: Preservation** - Matches and Stages outside the bug condition
  - **IMPORTANT**: Follow observation-first methodology
  - New file `core/src/test/kotlin/com/kingmoth/core/combat/FightEnergyPreservationTest.kt`, written only against the existing API
  - Non-bug domain (`isBugCondition` false): both pools in `0 until rounds`, inputs drawn from move, jump, crouch, attack and block actions with no dash, and Matches filtered so no stuck sudden-death tick occurs
  - Observe on UNFIXED code, then write each observation as a property:
    - Small-pool Matches: energy carries over unchanged between rounds, never rises inside a round, stays in `0..pool`, and `result.remainingEnergyA/B` equals the final energy
    - Cost and refusal, stated against the energy the Fighter holds before the step (not the pool), so the property also holds after the fix for any pool: an affordable punch, kick, combo or block is charged exactly once from the combat table; a press below cost or at 0 energy is refused, energy is unchanged, `InsufficientEnergy` is emitted and the indicator is set to `insufficientEnergyIndicatorTicks` (30)
    - Movement at any energy, including 0: walk, jump and crouch work; a single `Move` or a held `Move` moves exactly `moveSpeedPerTick` per free tick
    - Keyboard jump and crouch: `InputMapping.fromKeyboard` maps `DPAD_UP`/`W` to `Jump` and `DPAD_DOWN`/`X` to `CrouchStart`
    - Lunara's Lunar Drift special moves toward the opponent at its configured speed during startup and costs its configured energy
    - Round resets restore positions, facing, round-start health, and clear attacks, blocks, jumps, crouches, buffered attacks and the indicator
    - KO, time-up with unequal health and time-up with equal health award the round, award it to the higher health, or start sudden death; sudden death with an affordable attack or an attack in progress ends only on a KO
    - The Match ends exactly when a Fighter first reaches `roundsToWin`
    - Attack presses while busy or airborne are buffered for `inputBufferTicks` and start when free if the held energy allows
    - The computer opponent with a pool below `rounds` follows the same energy rules and is deterministic per seed
    - A Fighter with 0 health is refused at Match entry
    - Determinism: the same inputs and seed give identical states
    - Stages: for random Stage input logs and seeds, `StageEngine` uses a single pool (`CampaignRules.remainingEnergy` matches the player's energy) and ignores jump and crouch
  - Use Kotest Property with at least 100 iterations per property
  - Run `./gradlew :core:test --tests "com.kingmoth.core.combat.FightEnergyPreservationTest"` on UNFIXED code
  - **EXPECTED OUTCOME**: Tests PASS (this confirms baseline behavior to preserve)
  - Mark task complete when tests are written, run, and passing on unfixed code
  - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8, 3.9, 3.10, 3.11, 3.12, 3.13, 3.15, 3.16_

- [ ] 3. Fix for round energy at zero, endless sudden death and missing dash

  - [x] 3.1 Add the dash block to the combat table with startup validation
    - `core/src/main/resources/config/combat.json`: add `"dash": { "distance": 48, "durationTicks": 8, "energyCost": 2, "doubleTapWindowTicks": 8 }` and raise `"version"` to 2
    - `core/.../config/CombatTable.kt`: add `@Serializable data class DashDef(distance, durationTicks, energyCost, doubleTapWindowTicks)` with KDoc and a required `dash: DashDef` field with no default
    - In `problems()`: `dash.distance`, `dash.durationTicks` and `dash.doubleTapWindowTicks` positive; `dash.energyCost` not negative; `dash.distance` in `1..arenaWidth`; `dash.distance > moveSpeedPerTick * dash.durationTicks`. Each problem names its `dash.*` field
    - Add `public val regularRounds: Int get() = 2 * roundsToWin - 1` with KDoc
    - Unit tests in `ConfigLoaderTest.kt`: each invalid dash value names its field, and a `combat.json` text with the `dash` block or one dash field removed fails loading with the field name
    - _Bug_Condition: dashBug in isBugCondition(X) from design_
    - _Expected_Behavior: Property 6 (dash configuration) from design_
    - _Preservation: no fallback defaults in code (architecture rules)_
    - _Requirements: 2.9, 2.16_

  - [x] 3.2 Add the RoundEnergy rules and new combat types
    - New `core/.../combat/RoundEnergy.kt`: public `object RoundEnergy` with KDoc, `share(pool, rounds) = pool / rounds`, `opening(pool, rounds) = share + pool % rounds`, and `release(f: FighterState): FighterState` that adds `roundShare` and decrements `unreleasedShares` when above 0, otherwise returns `f` unchanged
    - `core/.../combat/Combat.kt`: add `Action.Dash(dir: Dir)`, `DashPhase(dir: Dir, elapsed: Int)`, sealed `MatchOutcome` with `Won(side: Side)` and `Draw`, a `DashStarted(side, dir)` `CombatEvent`, and update the `RoundEnded` KDoc (`winner == null` means sudden death follows, or a draw when followed by `MatchEnded` with `Draw`)
    - Add `DashArc.step(i, dash) = distance*(i+1)/duration - distance*i/duration` (integer division) with KDoc
    - Unit tests: `share` and `opening` for pools 0, 1, 2, 3, 20, 21 and 30 with the bundled `regularRounds`; `release` with and without unreleased shares; `DashArc` steps sum to `dash.distance` for the bundled dash
    - _Bug_Condition: energyBug and dashBug in isBugCondition(X) from design_
    - _Expected_Behavior: Property 1 and Property 4 from design_
    - _Preservation: pools below `regularRounds` give share 0 and opening equal to the pool, matching today's round 1_
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 2.11, 2.14_

  - [x] 3.3 Apply the per-round energy allocation in CombatEngine
    - `FighterState`: add `roundShare: Int = 0`, `unreleasedShares: Int = 0`, `dash: DashPhase? = null` and `val remainingPool: Int get() = energy + unreleasedShares * roundShare` with KDoc. The defaults keep `StageEngine` on a single pool
    - `startFighter`: `energy = RoundEnergy.opening(pool, table.regularRounds)`, `roundShare = RoundEnergy.share(...)`, `unreleasedShares = table.regularRounds - 1`, `startEnergy = pool`
    - `resetRound`: apply `RoundEnergy.release` to both Fighters for both `ROUND` and `SUDDEN_DEATH`, clear `dash`, and replace the "energy carries over" KDoc with the allocation rule
    - `MatchResult`: replace `winner: Side` with `outcome: MatchOutcome`; `remainingEnergyA/B = a/b.remainingPool`
    - _Bug_Condition: energyBug in isBugCondition(X) from design_
    - _Expected_Behavior: expectedBehavior(X, states) energy clauses from design (opening, leftover + share, single release, bounds, result energy)_
    - _Preservation: energy never rises inside a round; round resets unchanged otherwise (3.3, 3.7)_
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 2.5, 2.7, 3.3, 3.7, 3.14_

  - [x] 3.4 Add the sudden-death exit and draw outcome
    - `MatchState`: add `lastHitTickA: Long?`, `lastHitTickB: Long?` and `roundWinner: Side?`. `resolveAttacks` sets the attacker's last-hit tick on every `Hit` event, blocked or not, never on `Absorbed`. `awardRound` sets `roundWinner`; `resetRound` clears it
    - `FighterRules.canAffordAnyAttack(f)`: `f.energy > 0 && AttackKind.entries.any { f.energy >= moves.def(f, it).energyCost }`, so roster special costs count
    - `endRoundIfDone`: keep the KO and time-up branches first and unchanged; then when `phase == SUDDEN_DEATH`, both `action == null` and neither Fighter can afford any attack, call `resolveStuck`
    - `resolveStuck`: higher health wins the round; with equal health the later of `lastHitTickA` and `lastHitTickB` wins; with no hit in the Match or equal last-hit ticks, call `endDraw`
    - `endDraw`: emit `RoundEnded(null)` and `MatchEnded(MatchResult(MatchOutcome.Draw, ...))`, set phase `MATCH_END`, add no round win
    - Unit tests for `resolveStuck`: higher health, equal health with A last, equal health with B last, equal last-hit ticks (draw), and no hit at all (draw)
    - _Bug_Condition: stuckBug in isBugCondition(X) from design_
    - _Expected_Behavior: Property 3 from design_
    - _Preservation: KO and time-up rules unchanged; sudden death with an affordable attack or an attack in progress ends only on a KO (3.8, 3.9, 3.10)_
    - _Requirements: 2.6, 3.8, 3.9, 3.10_

  - [x] 3.5 Add the dash action to FighterRules and CombatEngine
    - `FighterRules.applyOne`: add `is Action.Dash -> startDash(f, action.dir, side, events)`, keep the `when` exhaustive with no `else`, and ignore `Jump` and `CrouchStart` while `f.dash != null`
    - `startDash`: airborne, attacking, blocking, crouching or already dashing returns the Fighter unchanged with no event; `energy < dash.energyCost || energy == 0` emits `InsufficientEnergy` and sets `indicatorTicks`; otherwise deduct the cost once, set `dash = DashPhase(dir, 0)` and emit `DashStarted`
    - Busy while dashing: `attackOrBuffer` buffers during a dash, the `free` check in `applyInputs` requires `dash == null`, and `startBlock` returns early while dashing
    - `advanceDash`: increment `elapsed`, clear `dash` at `durationTicks`; call it from `step` next to `advanceJump`
    - `resolveMovement`: add a branch ahead of the Lunar Drift branch for `fighter.dash != null` that steps `DashArc.step(elapsed, table.dash) * dir.sign` through the existing `movedX`; a dashing Fighter ignores `Move` that tick
    - `StageEngine`: add `is Action.Dash` to the Stage input filter (line 169) so Stages and the server's Stage replay ignore dashes
    - `ComputerOpponent`: compile against the new types only; it never emits `Action.Dash`
    - _Bug_Condition: dashBug in isBugCondition(X) from design_
    - _Expected_Behavior: Property 4 from design (accept, single charge, refusal for energy with indicator and walking, silent refusal while busy, clipping by Arena edges and opponent)_
    - _Preservation: Lunar Drift unchanged; walking, jumping and crouching at any energy; Stages single pool and no dash (3.4, 3.5, 3.6, 3.12, 3.13)_
    - _Requirements: 2.11, 2.12, 2.13, 2.14, 3.4, 3.6, 3.12, 3.13_

  - [x] 3.6 Add DashGesture and InputMapping.movePress
    - New `core/.../combat/DashGesture.kt`: public immutable `data class DashGesture(val lastDir: Dir?, val lastTick: Long)` with a `NONE` companion and `press(dir, tick, windowTicks): Pair<DashGesture, Action.Dash?>`. It returns a dash and resets to `NONE` when `dir == lastDir && tick - lastTick <= windowTicks`, otherwise records `(dir, tick)`. KDoc on all public members
    - `InputMapping`: take `dash: DashDef` beside `controls`; add `movePress(gesture, control, tick)` returning the next gesture and an optional `Action.Dash` for `MOVE_LEFT`/`MOVE_RIGHT` DOWN presses and the unchanged gesture for other controls; add `keyboardControl(key: String): ControlAction?`. `fromKeyboard` and `toAction` stay as they are
    - Update every `InputMapping(...)` construction (`CombatPropertyTest` Property 21, `PracticeMatch`/`PracticeViewModel`, `VersusControls`, any Stage keypad path) to pass `config.combat.dash`
    - _Bug_Condition: dashBug in isBugCondition(X) from design_
    - _Expected_Behavior: Property 5 from design_
    - _Preservation: a single push or a hold never dashes (3.5); keypad mapping unchanged (3.13)_
    - _Requirements: 2.9, 2.10, 3.5, 3.13_

  - [x] 3.7 Extend the protocol with dash inputs and the match outcome
    - `protocol/.../Api.kt`: add `InputAction.DASH_LEFT` (`"dashLeft"`) and `DASH_RIGHT` (`"dashRight"`), carrying no stats or energy
    - Add enum `MatchOutcomeDto { WON, LOST, DRAW }` and replace `ServerMsg.MatchEnded.youWon: Boolean` with `outcome: MatchOutcomeDto`; `remainingEnergy` is the remaining pool
    - Tests in `ProtocolSchemaTest.kt`: `DASH_LEFT`/`DASH_RIGHT` serialize as `"dashLeft"`/`"dashRight"` through `KingMothJson`, and `MatchEnded` round-trips each `MatchOutcomeDto`
    - _Bug_Condition: dashBug and stuckBug (draw) in isBugCondition(X) from design_
    - _Expected_Behavior: Property 4 and Property 3 over the wire_
    - _Preservation: no client stats or energy accepted (server authority)_
    - _Requirements: 2.6, 2.7, 2.9, 2.15_

  - [x] 3.8 Apply the fix in the server's ranked Match host
    - `server/.../ranked/MatchHost.kt`: map `DASH_LEFT`/`DASH_RIGHT` to `Action.Dash` in `toAction`; raise `MAX_INPUTS_PER_TICK` from 3 to 4 (move, dash, jump or crouch, attack) and update its comment
    - Make `HostedResult` sealed: `Won(winner, loser, byForfeit, remainingEnergyWinner, remainingEnergyLoser)` and `Draw(playerA, playerB, remainingEnergyA, remainingEnergyB)`, remaining energy from `remainingPool`
    - `tick` and `end` take a `MatchOutcome`; a forfeit is always `Won`; a draw sends `MatchEnded(DRAW, ...)` to both players
    - `RatingStore.recordDraw(a, b)`: insert the `matches` row with `winner` NULL (the column is already nullable in `V1__init.sql`), leave both ratings unchanged, return the current ratings. No `RatingFormula` change
    - `RankedService`: handle each `HostedResult` case with an exhaustive `when`
    - _Bug_Condition: stuckBug and dashBug in isBugCondition(X) from design_
    - _Expected_Behavior: Property 3, Property 4 and Property 6 (server and client run the same engine)_
    - _Preservation: server derives stats and energy from the Workout_Ledger and rejects client-submitted values; win and loss rating updates unchanged_
    - _Requirements: 2.6, 2.7, 2.11, 2.12, 2.15_

  - [x] 3.9 Route touch and keyboard presses through the gesture in pixel-ui
    - `pixel-ui/.../VersusControls.kt`: hold a `DashGesture` and a tick counter that `drain()` increments; every move DOWN press from `syncStick` or from a key goes through `mapping.movePress`; a resulting `Action.Dash` is queued and emitted in the next `drain()` ahead of the held moves, so a refused dash still walks
    - Add `onKey(keyName: String, press: Press): Boolean` mapping through `mapping.keyboardControl`, with a `keysHeld` set that joins `stickHeld` and `pointers` in `drain()`
    - `pixel-ui/.../PixelFightView.kt`: override `onKeyDown` and `onKeyUp`, ignore `event.repeatCount > 0` so a held key never counts as a double press, convert `KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")` and forward it to `controls.onKey`; request focus when the surface is created; change `onMatchEnd` to `(MatchOutcome) -> Unit`
    - `VersusFrame.kt`: replace `winner: Side?` with `outcome: MatchOutcome?` (set at `MATCH_END`) and take `roundWinner` from `MatchState.roundWinner`; `energy` stays the round energy updated every tick
    - `VersusScene.kt`: victory pose only for `Won(side)` or `roundWinner == side`; the end banner draws "DRAW" for `Draw`; a dashing Fighter uses the existing walk strip (no new art)
    - _Bug_Condition: dashBug in isBugCondition(X) from design_
    - _Expected_Behavior: Property 5 (same gesture for touch and keyboard) and requirement 2.8 (HUD shows round energy)_
    - _Preservation: held stick or key walks and never dashes; keyboard jump and crouch keep working (3.4, 3.5)_
    - _Requirements: 2.8, 2.9, 2.10, 3.4, 3.5_

  - [x] 3.10 Show the outcome in Practice
    - `feature-modes/.../PracticeViewModel.kt`, `PracticeScreen.kt`, `PracticeMatch.kt`: `PracticeEvent.Ended(outcome: MatchOutcome)` and `PracticeUiState.Finished(outcome: MatchOutcome, ...)`; the screen shows "You win", "The computer wins" or "Draw" from an exhaustive `when` with no `else`
    - Construct `InputMapping(config.controls, config.combat.dash)`
    - _Bug_Condition: stuckBug (draw) in isBugCondition(X) from design_
    - _Expected_Behavior: Property 3 from design_
    - _Preservation: win screens unchanged for a decided Match (3.10)_
    - _Requirements: 2.6, 3.10_

  - [x] 3.11 Restate the existing energy properties for the per-round rule
    - `CombatPropertyTest` Property 22: state the cost and refusal check against the round energy the Fighter holds (`state.a.energy` after `newMatch`), not the pool
    - `CombatPropertyTest` Property 23: `s.a.energy in 0..pool` and `s.a.remainingPool in 0..pool` on every tick, and `result.remainingEnergyA/B == last.a/b.remainingPool`
    - `MovesPropertyTest` computer-opponent check: bounds stated against `remainingPool` and the starting pool
    - Update Property 20 and any other test that reads `MatchResult.winner` to `MatchOutcome`
    - This is the intended rule change from kingmoth Requirement 7.2, not a regression
    - _Bug_Condition: energyBug in isBugCondition(X) from design_
    - _Expected_Behavior: Property 1 bounds and result energy_
    - _Preservation: Properties 17 to 23 keep their intent (3.1, 3.2, 3.14)_
    - _Requirements: 2.4, 2.5, 2.7, 3.1, 3.2, 3.14_

  - [ ] 3.12 Write the energy, sudden-death and dash property tests
    - **Property 1: Bug Condition** - Per-round energy allocation over random Matches: random pools 0 to 600, random roster fighters, random input sequences up to 2000 ticks including attacks, blocks and dashes; check opening energy, `leftover + share` per round start, single release per share, `0 <= energy`, `remainingPool <= startEnergy`, energy never rising inside a round, single charge for any affordable action in round 2 or later, and result energy equal to `remainingPool`
    - **Property 3: Bug Condition** - Sudden death always ends: random pools spent down by the inputs, equal or unequal health and random hits drive Matches into sudden death; on any stuck tick the round ends on that tick with the higher-health winner, else the later last hitter, else `MatchOutcome.Draw` with phase `MATCH_END` and no round awarded (equal last-hit ticks give a draw); no Match stays in `SUDDEN_DEATH` past a stuck tick
    - **Property 4: Bug Condition** - Dash in either direction: random Fighter states, positions near the Arena edges and the opponent, energy around `dash.energyCost`, random directions; check acceptance with one charge of `dash.energyCost`, total displacement `dash.distance` over `dash.durationTicks` minus edge or opponent clipping, never passing through the opponent, refusal for energy with unchanged energy, `InsufficientEnergy`, a 30-tick indicator and a same-tick `Move` still walking, and silent refusal while airborne, attacking, blocking, crouching or dashing
    - Put them in `core/src/test/kotlin/com/kingmoth/core/combat/FightEnergyPropertyTest.kt`, read every value from the bundled config, at least 100 iterations each
    - _Bug_Condition: energyBug, stuckBug and dashBug in isBugCondition(X) from design_
    - _Expected_Behavior: Properties 1, 3 and 4 from design_
    - _Preservation: Preservation Requirements from design_
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 2.5, 2.6, 2.7, 2.11, 2.12, 2.13, 2.14_

  - [ ] 3.13 Write the gesture, determinism and configuration property tests
    - **Property 5: Bug Condition** - Same dash gesture for touch and keyboard: random press sequences with gaps around `dash.doubleTapWindowTicks`; `DashGesture` emits `Action.Dash(dir)` exactly when a DOWN press of a move control follows a DOWN press of the same control within the window with no other move press between, the press after a dash starts a new gesture, and stick-style and keyboard-style sequences through `InputMapping.movePress` give identical action lists and identical Matches
    - **Property 6: Bug Condition** - Determinism and dash configuration: replaying the same random inputs, including dashes and stuck sudden death, gives identical states, dashes, round energy, unreleased shares and outcomes; random mutations of the real `combat.json` text that remove the `dash` block, remove a field, make `distance`, `durationTicks` or `doubleTapWindowTicks` non-positive, make `energyCost` negative, put `distance` above `arenaWidth`, or make the dash no faster than walking produce a load error naming the field
    - Extend `InputMappingPropertyTest` (Property 21) so the keyboard and touch equivalence covers dash sequences
    - _Bug_Condition: dashBug in isBugCondition(X) from design_
    - _Expected_Behavior: Properties 5 and 6 from design_
    - _Preservation: Property 21 input equivalence and 3.16 determinism_
    - _Requirements: 2.9, 2.10, 2.15, 2.16, 3.16_

  - [ ] 3.14 Write the ranked server integration tests
    - In `server/src/test/kotlin/com/kingmoth/server/RankedMatchTest.kt`, using the real application module in the Ktor test host and real PostgreSQL (`KINGMOTH_TEST_DATABASE_URL` when set, otherwise the local PostgreSQL server binary started for the test run); accounts and ledger records created through the real REST endpoints
    - Ranked Match with dash: two accounts connect over the WebSocket, one sends `dashLeft` and the other `dashRight`; snapshots show the dash displacement and `energy` falls by the dash cost once; a `dashLeft` with too little energy gives a snapshot with `insufficientEnergy = true` and no energy change
    - Per-tick input limit: a tick with 4 inputs (move, dash, jump, attack) is accepted, and a tick with 5 is rejected the same way 4 was rejected before
    - Ranked round 2 energy: after a player spends round-1 energy and the opponent wins round 1, the first round-2 snapshot shows `energy == leftover + share` and a punch in round 2 is accepted
    - Ranked draw: two accounts with identical real ledger records spend their round energy on whiffed punches in round 1, let it time out, and do the same in sudden death; both receive `MatchEnded(outcome = DRAW)`, the `matches` row has `winner` NULL, and both ratings are unchanged (runs about 65 s with the bundled table)
    - _Bug_Condition: energyBug, stuckBug and dashBug in isBugCondition(X) from design_
    - _Expected_Behavior: Properties 1, 3, 4 and 6 on the authoritative server engine_
    - _Preservation: win and loss rating updates and ledger-derived stats unchanged_
    - _Requirements: 2.2, 2.5, 2.6, 2.7, 2.11, 2.12, 2.15_

  - [ ] 3.15 Sync the main kingmoth spec documentation
    - `.kiro/specs/kingmoth/requirements.md`: replace the per-Match carry-over wording of Requirement 7.2 with the per-round allocation (opening share plus remainder, one share released per later round or sudden-death round, unspent energy carries forward, no gain inside a round), and add the dash and the sudden-death exit with the draw
    - `.kiro/specs/kingmoth/design.md`: update the `MatchResult` sketch to `outcome: MatchOutcome` with `remainingEnergyA/B` as the remaining pool, and restate Properties 22 and 23 to match task 3.11
    - Run `validate_spec_format` on both documents if they are spec documents and fix any errors
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 2.6, 2.7_

  - [ ] 3.16 Verify bug condition exploration test now passes
    - **Property 1: Expected Behavior** - Per-round energy allocation and sudden-death exit
    - **IMPORTANT**: Re-run the SAME test from task 1 - do NOT write a new test
    - The test from task 1 encodes the expected behavior
    - When this test passes, it confirms the expected behavior is satisfied
    - Run `./gradlew :core:test --tests "com.kingmoth.core.combat.FightEnergyBugConditionTest"`
    - **EXPECTED OUTCOME**: Test PASSES (confirms bug is fixed)
    - _Requirements: 2.1, 2.2, 2.3, 2.5, 2.6_

  - [ ] 3.17 Verify preservation tests still pass
    - **Property 2: Preservation** - Matches and Stages outside the bug condition
    - **IMPORTANT**: Re-run the SAME tests from task 2 - do NOT write new tests
    - Run `./gradlew :core:test --tests "com.kingmoth.core.combat.FightEnergyPreservation*"` (task 2 split the tests over four files plus a support file)
    - Add one Stage case now that `Action.Dash` exists: a Stage input log with dashes mixed in gives the same states as the same log without them
    - **EXPECTED OUTCOME**: Tests PASS (confirms no regressions)
    - Confirm all tests still pass after fix (no regressions)
    - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8, 3.9, 3.10, 3.11, 3.12, 3.13, 3.15, 3.16_

- [ ] 4. Checkpoint - Ensure all tests pass
  - Run `./gradlew check` (all module tests, ktlint, detekt) and fix every failure and violation without adding suppressions or disabling rules
  - Manual check on a physical Pixel 6a in Practice: spend all round-1 energy and confirm punches and blocks work in round 2; double-push the stick left and right to dash both ways; double-press `A`/`D` and `DPAD_LEFT`/`DPAD_RIGHT` on a connected keyboard to dash; confirm a held key or held stick walks without dashing; confirm "NO ENERGY" on a dash at low energy; confirm the HUD energy updates at the start of each round
  - Manual check of a full Campaign Stage on the device: one pool, no dash, jump or crouch on the keypad, and the server's Stage replay accepts the completion
  - Ensure all tests pass, ask the user if questions arise.
  - _Requirements: 2.8, 2.9, 2.10, 2.12, 3.4, 3.5, 3.13_

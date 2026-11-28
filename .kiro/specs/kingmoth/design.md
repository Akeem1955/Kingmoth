# Design Document

## Overview

KingMoth is a standalone fitness app with a game built on top of it.

- **Fitness app (fitness-first).** The app opens on the Fitness_Dashboard. Camera-verified workouts, GPS run tracking, water tracking, the food log and progress history all work without entering the Games_Section.
- **Caterpillar Phase.** The AR_Workout_View turns front-camera video of a player exercising into verified Reps for ten Supported_Exercises. A SceneView 3D Caterpillar_Model, drawn as a transparent overlay on the camera feed, grows beside the player with each Rep.
- **Moth Phase.** Verified activity becomes a 2D pixel-art Fighter whose actions spend a non-refillable Energy_Pool.
- **Four modes, two styles.** Modes 1 to 3 (Tournament, Ranked, Duel) are online 1v1 fights in the Versus_Style (Bruce Lee Iron Fist), run on a server that owns the authoritative fight state. Mode 4 (Campaign) is a single-player side-scroller in the Campaign_Style (God of War J2ME), run on the client from server-derivable stats.
- **What feeds each mode.** Modes 1 and 3 use Camera_Verified Reps only. Modes 2 and 4 also use Verified_Runs (Stamina), Rejuvenation (water), the Nutrition_Bonus (food) and the Challenge_Bonus. Self_Reported effects are capped below verified activity.

### Platform Decision (resolves the open question)

| Decision | Choice |
|---|---|
| Target platform | Native Android app, Kotlin, minSdk 26, targetSdk 35 |
| Reference device (Req 8.7) | Google Pixel 6a: Tensor G1, 6 GB RAM, 1080x2400 display, Android 14 (API 34). This is a 2022 mid-range phone. A device in that tier is a deliberate floor, so flagship hardware has headroom. |
| Pose estimation | MediaPipe Pose Landmarker (`com.google.mediapipe:tasks-vision`), `pose_landmarker_lite` model, `LIVE_STREAM` running mode, GPU delegate with CPU fallback. Runs fully on device. |
| Camera capture | CameraX `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`) plus `Preview`, front camera by default |
| AR caterpillar | SceneView `io.github.sceneview:sceneview:4.69.5` (3D only, no `arsceneview`), a transparent `SceneView` composable over the camera preview |
| Android toolchain (required by SceneView 4.69.5) | compileSdk 37, AGP 9.4.0 or newer, Kotlin 2.3 or newer, Java and Kotlin JVM target 21. minSdk 26 and targetSdk 35 are unchanged (SceneView needs minSdk 24 or higher). |
| Combat rendering | Custom `SurfaceView` with a fixed 30 Hz simulation, drawing HD 2D art (2400x1080 Arenas, 512x512 Fighter cells) at the display's resolution with filtered scaling, fullscreen. Used for both Versus_Style and Campaign_Style. |
| Menus, fitness screens and HUD chrome outside the fight | Jetpack Compose |
| Run tracking | Fused Location Provider (`play-services-location`), `TYPE_STEP_COUNTER` sensor, a foreground service of type `location` |
| Health data import | Health Connect (`androidx.health.connect:connect-client`), steps and hydration read only |
| Food lookup | ML Kit barcode scanning (bundled model, on device), Open Food Facts API (called from the client), the Gemini API for text search and Food_Photo recognition, including nutrient values (called only through the server Nutrition_Proxy) |
| Run map | Maps Compose (Google Maps SDK for Android), with an API key restricted to the app package and signing certificate |
| Server | Kotlin on Ktor (WebSocket for matches, REST for ledger, accounts, leaderboard, activity and the Nutrition_Proxy), PostgreSQL on Cloud SQL, deployed on Cloud Run |
| Shared code | A pure-Kotlin/JVM `core` Gradle module (Stat_Converter, Combat_Engine, rating, validators, run plausibility, daily pool, challenge rotation, campaign rules, config loading) used by both client and server |

SceneView 4.18.0 is the documented fallback for an older toolchain (AGP 8.x, compileSdk 36, Kotlin 2.2, JVM 17). KingMoth does not use it.

`sceneview` merges the `INTERNET` and `VIBRATE` permissions into the manifest. KingMoth needs `INTERNET` anyway and keeps `VIBRATE` for the Rep confirmation haptic.

**Why Android.** Pose estimation must run on device (Req 12.7), at 15 fps or more (Req 1.2), alongside a 30 fps fight (Req 8.7). MediaPipe Pose Landmarker has a first-party Android Tasks API with live-stream mode, and its lite model targets this class of phone. The Pixel 6a is cheap and widely available for test labs. Kotlin lets the client and server share one deterministic Combat_Engine, which is what makes server authority (Req 13) cheap to build and test.

### AR workout view with SceneView (Req 1)

The AR in KingMoth is the camera workout itself: the player sees themselves on the front camera, the pose overlay checks their form, and a 3D caterpillar grows beside them with each verified Rep. The workspace `llms.txt` (SceneView 4.69.5 API reference) is the source for the SceneView parts below.

**Why not `ARSceneView`.** `ARSceneView` runs an ARCore session that takes over the camera. On the front camera ARCore supports only face tracking, and it has no body-pose API. The player must face the screen while exercising, so the front camera is required, and CameraX must own it to feed MediaPipe. KingMoth therefore uses the plain 3D `SceneView` composable as a transparent layer and places the model from MediaPipe keypoints. Only the `sceneview` artifact is needed.

**Layer stack (bottom to top):**
1. CameraX `PreviewView` showing the front camera, mirrored.
2. A Compose `Canvas` drawing the 33 MediaPipe keypoints and skeleton lines (Req 1.3).
3. The SceneView_Overlay: `SceneView(surfaceType = SurfaceType.TextureSurface, isOpaque = false, frameRatePolicy = FrameRatePolicy.OnDemand(maxFps = 30))`, with `rememberEngine()`, `rememberModelLoader(engine)` and `rememberModelInstance(modelLoader, "models/caterpillar.glb")`. `TextureSurface` is needed because only a `TextureView` supports alpha blending over the preview.
4. The Compose workout HUD (Rep count, Hold_Time, prompts, form faults).

**Placing the caterpillar.** `CaterpillarAnchor` (pure Kotlin, in `feature-workout`) takes the tracked pose and returns a screen point beside the body: the hip midpoint offset horizontally by the configured fraction of the shoulder width, toward the side with more free space. The overlay converts that point to a world position with `Camera.viewToWorld` at a fixed configured depth, and `ModelNode(modelInstance, scaleToUnits = caterpillarScale(...), autoAnimate = false, animationName = ...)` draws the model. The position is smoothed with a short exponential filter so keypoint jitter does not shake the model, and it updates within one processed frame (Req 1.9).

**Growth and animation.** `caterpillarScale(energy, cap, minSize, maxSize)` from `core` sets `scaleToUnits` (Req 4.7). On `RepCounted` the overlay sets `animationName = "Grow"` and returns to `"Idle"` when the clip ends (Req 1.10). Rejuvenation plays `"Rejuvenate"` (Req 18.7). Node composables need no import. Top-level functions come from `io.github.sceneview`.

**Frame budget.** `OnDemand(maxFps = 30)` keeps the overlay from drawing faster than the pose pipeline needs, so it cannot starve MediaPipe (Req 1.12). The Pixel 6a device benchmark measures pose fps with the overlay running.

**Failure.** If `rememberModelInstance` stays null past the load timeout or the engine reports an error, the overlay is removed and an "AR caterpillar unavailable" indicator is shown. Pose tracking and counting continue. No substitute model is drawn (Req 1.11).

**Privacy.** Camera frames and keypoints stay in the app process. The overlay receives only a screen point and a scale.

### Design Decisions

1. **Deterministic integer simulation.** Combat_Engine uses integer fixed-point math and a 30 Hz tick. The same inputs always produce the same state. This enables property tests, reconnect-resume (Req 13.5), and an identical engine on client and server.
2. **Server is the only authority for online matches.** Clients send inputs only. Stats and energy always come from the Workout_Ledger (Req 13.8). The client renders the latest server snapshot and does not predict combat results.
3. **Order-independent stat derivation.** Stat_Converter is a function of per-exercise Rep counts only, so timestamps and order cannot matter (Req 4.5).
4. **Rep records are idempotent.** Each record has a client-generated UUID. The ledger deduplicates on it (Req 3.6), which makes retry safe.
5. **Anti-cheat is layered and best effort.** Source liveness checks run on device. The server adds plausibility checks. No on-device check is claimed to be unbreakable.
6. **Fitness-first navigation.** The start destination is the Fitness_Dashboard. The Games_Section is one bottom-navigation destination among Today, Workout, Run, Nutrition, History and Games. No fitness screen depends on a game module (Req 14.1, 14.4).
7. **Mode pool isolation is a type, not a convention.** `core` derives each mode's pool through a `PoolScope` (`TOURNAMENT`, `LIFETIME`, `DUEL`, `CAMPAIGN_DAY`). Only `LIFETIME` and `CAMPAIGN_DAY` accept `RunTotals` and `DailyBonuses` parameters, so Modes 1 and 3 cannot receive Self_Reported effects (Req 9.13, 11.14, 18.9, 19.11).
8. **Campaign runs on the client, stats stay derivable.** Mode 4 has no opponent, so the shared Combat_Engine runs locally with a seeded RNG. The inputs to the Daily_Activity_Pool are records the server also holds. On sync the server re-derives the pool and revokes any Stage completion that relied on rejected records (Req 20.11 to 20.13).
9. **All balance and content data is config.** Form_Rules, the conversion table, the combat table, activity limits, nutrition tolerances, Workout_Plans, Daily_Challenge rotation, Run_Challenges, Stages, Enemy_Waves and enemy definitions are versioned JSON files in `core/src/main/resources/config/`. `ConfigLoader` validates every file at startup and fails with a named error. Code has no fallback values. The defaults listed in this document are the initial contents of those files.

## Architecture

```mermaid
flowchart LR
  subgraph Android["Android client (Kotlin)"]
    subgraph FW["feature-workout"]
      CAM[CameraX front camera] --> PE[Pose_Estimator<br/>MediaPipe Pose Landmarker]
      CAM --> LIVE[SourceLivenessCheck]
      PE --> FV[FormVerifier<br/>10 exercises, Form_Rules]
      LIVE --> FV
      PE --> ANCHOR[CaterpillarAnchor]
      ANCHOR --> SV[SceneView_Overlay<br/>transparent SceneView + ModelNode]
      FV --> SV
    end
    subgraph FA["feature-activity"]
      GPS[Fused Location] --> RT[Run_Tracker<br/>foreground service]
      STEP[Step counter] --> RT
      HC[Health Connect<br/>steps, hydration]
      WATER[Hydration tracker + reminders]
    end
    subgraph FN["feature-nutrition"]
      BAR[ML Kit barcode] --> OFF[Open Food Facts client]
      SEARCH[Food search]
    end
    FF[feature-fitness<br/>Dashboard, History, Charts]
    subgraph FC["pixel-ui / feature-modes / feature-campaign"]
      NET[MatchClient WebSocket]
      RENDER[PixelRenderer SurfaceView<br/>Versus_Style / Campaign_Style]
      CAMP[CampaignRunner<br/>core Combat_Engine + seeded PvE]
      NET --> RENDER
      CAMP --> RENDER
    end
    DATA[data: repositories,<br/>Room outbox, REST clients]
    FV --> DATA
    RT --> DATA
    WATER --> DATA
    OFF --> DATA
    SEARCH --> DATA
    HC --> DATA
    DATA --> FF
    DATA --> CAMP
  end
  subgraph Server["Server (Ktor, Cloud Run)"]
    API[REST API<br/>auth, ledger, activity, leaderboard]
    PROXY[Nutrition_Proxy]
    LEDGER[(Workout_Ledger<br/>Cloud SQL PostgreSQL)]
    MM[Matchmaking_Service]
    HOST[MatchHost<br/>authoritative Combat_Engine @30Hz]
    TOUR[TournamentManager]
    DUEL[DuelManager]
    RATING[RatingService]
    SYNC[CampaignSync]
    CORE2[core: Stat_Converter, Combat_Engine,<br/>RunPlausibility, DailyPool]
  end
  GEM[(Gemini API)]
  OFFAPI[(Open Food Facts API)]
  SM[(Secret Manager)]
  DATA -- "Rep, run, hydration, food records (REST)" --> API
  DATA -- "food search" --> PROXY
  PROXY --> GEM
  SM --> PROXY
  OFF --> OFFAPI
  API --> LEDGER
  MM --> HOST
  TOUR --> MM
  DUEL --> MM
  HOST --> RATING
  LEDGER --> CORE2
  CORE2 --> HOST
  CORE2 --> SYNC
  DATA -- "Stage results" --> SYNC
  NET <-- "inputs / snapshots (WebSocket)" --> HOST
```

### Module layout

The layout follows the steering architecture rules: dependencies point inward, feature modules depend only on `core`, `data` and `protocol`, and feature modules never depend on each other. `app` wires navigation between them.

| Module | Contents | Depends on |
|---|---|---|
| `core` (JVM) | `ConfigLoader` and config schemas, `ConversionTable`, `StatConverter`, `PoolScope`, `DailyPool`, `CombatTable`, `CombatEngine` (Match and Stage), `EnemyAi`, `RatingFormula`, `UsernameValidator`, `SprintTimerValidator`, `BracketBuilder`, `Pairing`, `PixelScaler`, `FormRules`, `RunPlausibility`, `StaminaConverter`, `ChallengeRotation`, `StageUnlock`, `StreakCalculator`, `GoalValidator`, `NutrientMath` | none |
| `protocol` (JVM) | Serializable DTOs shared by client and server (kotlinx.serialization) | none |
| `data` (Android) | Repositories, Room database (outbox for Rep, run, hydration and food records, Campaign results), Ktor client REST, Open Food Facts client, Health Connect reader, DataStore for settings | `core`, `protocol` |
| `feature-fitness` | Fitness_Dashboard, goals, progress history and charts, Streak display | `core`, `data` |
| `feature-workout` | AR_Workout_View, `PoseEstimator`, `FormVerifier`, `SourceLivenessCheck`, `CaterpillarAnchor`, SceneView_Overlay, workout library, Workout_Plans, Daily_Challenge screen | `core`, `data` |
| `feature-activity` | Run_Tracker foreground service and map screen, step counter, hydration tracker and reminder worker, Health Connect permission flow | `core`, `data` |
| `feature-nutrition` | Barcode scanner (ML Kit), food search, Food_Log, nutrient totals | `core`, `data` |
| `pixel-ui` (Android library, not a feature) | `PixelRenderer`, Versus_Style and Campaign_Style HUDs, keypad and d-pad touch overlays, input mapping, hatching animation, `AssetLoader` | `core` |
| `feature-modes` | Tournament, ranked queue, Leaderboard and Duel screens, `MatchClient` | `core`, `data`, `protocol`, `pixel-ui` |
| `feature-campaign` | Stage list, `CampaignRunner`, Stage results and sync status | `core`, `data`, `pixel-ui` |
| `feature-account` | Registration, sign-in, profile, time zone, account deletion | `core`, `data` |
| `app` (Android) | `Application`, Hilt setup, navigation graph with the Fitness_Dashboard as start destination | all feature modules |
| `server` (Ktor) | REST, WebSocket, ledger, activity ingestion, Nutrition_Proxy, tournament, duel, matchmaking, Campaign sync | `core`, `protocol` |

`pixel-ui` is a shared rendering library, like `core` and `data`. It holds no screens or navigation, so `feature-modes` and `feature-campaign` can both use it without depending on each other.

### Workout pipeline

```mermaid
sequenceDiagram
  participant Cam as CameraX
  participant PE as Pose_Estimator
  participant FV as FormVerifier
  participant UI as Overlay/HUD
  participant OB as RepOutbox
  participant L as Workout_Ledger
  Cam->>PE: frame (latest only)
  PE->>FV: 33 landmarks + timestamp
  PE->>UI: anchor point for Caterpillar_Model
  FV->>UI: keypoints, prompts, Rep count, Grow animation
  FV->>OB: VerifiedRep (on session end)
  OB->>L: POST /reps (batch, UUIDs)
  alt success
    L-->>OB: accepted / alreadyAccepted
  else timeout 10s or error
    OB->>OB: keep, retry on connectivity, max 5
  end
```

### Online match flow

```mermaid
sequenceDiagram
  participant A as Client A
  participant S as MatchHost
  participant B as Client B
  A->>S: Input(seq, action)
  B->>S: Input(seq, action)
  loop every tick (33 ms)
    S->>S: validate inputs against CombatTable, step engine
    S-->>A: Snapshot(tick, state)
    S-->>B: Snapshot(tick, state)
  end
  Note over S: disconnect: keep state 30 s, resume on reconnect
```

Snapshots are sent at 30 Hz. A snapshot is small (two fighters, timers), so serialization stays well under the 200 ms p95 budget (Req 13.3). Accepted inputs are applied on the next tick, so worst-case server-side latency is one tick (33 ms) plus network time.

## Components and Interfaces

### Workout_Tracker (client)

```kotlin
interface PoseEstimator {
    fun start(onResult: (PoseFrame) -> Unit)   // PoseFrame = 33 landmarks w/ visibility + timestampMs
    fun stop()
}

class FormVerifier(private val rules: FormRules) {
    // Time enters through PoseFrame.timestampMs (monotonic), so the verifier is pure.
    fun onFrame(state: TrackerState, frame: PoseFrame): Pair<TrackerState, List<TrackerEvent>>
    // TrackerEvent: RepCounted, RepRejected(fault), HoldTick, HoldPaused(fault), HoldResumed,
    //               BodyLost, BodyFound, AdjustPosition, MultiplePeople
}

interface SourceLivenessCheck {
    fun onCameraFrame(meta: FrameMeta): LivenessVerdict   // Live | Suspect(reason)
}
```

- **Form_Rules** (`FormRules` in `core`) are data: required keypoints, required camera orientation (`FRONT` or `SIDE`), the ordered cycle phases with the joint-angle conditions that enter each phase, per-phase thresholds, the fault name for each threshold, the minimum cycle duration, the hold tolerance and the Hold_Rep_Interval. They live in `config/form-rules.json` and are loaded at exercise selection (Req 2.1).
- **Cycle_Exercises** share one generic phase machine. A cycle completes when the phases occur in the configured order. Each threshold is checked in the phase where it applies, and the first failed threshold becomes `RepRejected(fault)`. Exercises with alternating sides count one Rep per side (lunge) or per left and right pair (mountain climber, high knees), as the rule file declares.
- **Hold_Exercises** (plank, wall sit) accrue Hold_Time from frame timestamps while every hold condition holds. Leaving tolerance pauses and keeps the value. `reps = holdSeconds / holdRepIntervalSeconds` (integer division).
- Camera-side, the library screen shows the orientation each exercise needs, because side-view exercises cannot be judged from the front.

| Exercise | Orientation | Angles measured (MediaPipe landmarks) | Cycle | Faults | Default stat |
|---|---|---|---|---|---|
| Pushup | Side | Elbow (shoulder-elbow-wrist), body line (shoulder-hip-ankle) | top, bottom, top | shallow depth, incomplete lockout, sagging body line | attack |
| Squat | Side | Knee (hip-knee-ankle), torso lean (shoulder-hip vs vertical) | stand, bottom, stand | shallow depth, excessive lean | health |
| Lunge | Side | Front and rear knee, torso vs vertical | stand, bottom, stand, per leg | shallow depth, leaning torso | health |
| Jumping jack | Front | Wrist height vs nose, ankle spread vs hip width | closed, open, closed | arms too low, feet too close | health |
| Situp | Side | Torso-thigh (shoulder-hip-knee) | lying, up, lying | incomplete situp, incomplete return | armor |
| Burpee | Side | Knee, body line, hip extension, ankle lift vs standing baseline | stand, squat, plank, squat, jump | named missing or failed phase | attack |
| Mountain climber | Side | Body line, hip-knee distance per leg | left drive, right drive | short knee drive, sagging body line | attack |
| High knees | Front | Knee height vs hip height per leg | left up, right up | knee below hip | health |
| Plank | Side | Body line | hold | sagging or piked hips | armor |
| Wall sit | Side | Knee angle, torso vs vertical | hold | knees too straight, leaning torso | armor |

Default Hold_Rep_Interval is 10 s for both hold exercises. Default minimum cycle durations (Req 3.2): pushup 0.8 s, squat 1.0 s, lunge 1.2 s per leg, jumping jack 0.5 s, situp 1.0 s, burpee 2.5 s, mountain climber 0.5 s per pair, high knees 0.4 s per pair. All of these are values in `form-rules.json`.
- **Body-lost handling**: more than 2 s without a detection pauses counting. Fewer than the required keypoints for more than 2 s shows the reposition prompt. Both clear when detection returns.
- **Multiple people**: configure the landmarker with `numPoses = 2`. The tracker follows the pose with the largest torso bounding box (closest to camera) and ignores the rest.
- **Camera lifecycle**: `ProcessCameraProvider.unbindAll()` on session end releases the camera. A watchdog flags a frame gap above 3 s as a camera error and preserves counters (Req 1.7).
- **Rolling frame rate**: a 1 s sliding window counter exposes `fps` for diagnostics and for the 15 fps check.
- **Camera switch** (Req 1.8): rebinding CameraX to the other lens keeps the `TrackerState`, so the Rep count and Hold_Time survive the switch. Front-camera preview and keypoints are mirrored together.

### SourceLivenessCheck (Req 3.1)

Heuristics combined by a simple vote. Each is a plug-in so they can be improved without touching the rest:
- Only frames from a CameraX-bound back/front physical camera are accepted. Virtual camera apps that present as a camera are detected through camera characteristics and package checks where the OS exposes them.
- **Static image**: inter-frame pixel variance on a downsampled luma plane stays near zero while the pose is "moving".
- **Looped video**: perceptual hash sequences that repeat with a fixed period.
- **Screen**: a small on-device classifier or moire and flicker detector on the downsampled frame.

On `Suspect`, the tracker marks all Reps since detection began as rejected, shows the invalid-source notice within 2 s, and keeps earlier Reps. The server also applies plausibility rules (maximum Reps per minute, minimum cycle time, session duration versus Rep span) and flags records for review. This is risk reduction and not a proof of authenticity.

### RepOutbox (client persistence, Req 3.4 to 3.7)

Room (SQLite) table of pending record sets. A WorkManager job with a network constraint retries submission. Each record set tracks `attempts`. After 5 failed attempts the state becomes `NEEDS_MANUAL_RESUBMIT` and the UI shows a manual resubmit action. Records are stored exactly as produced and are never modified.

### Stat_Converter (`core`)

```kotlin
data class RepCounts(val byExercise: Map<Exercise, Int>)          // verified Reps only
data class RunTotals(val verifiedMeters: Long, val completedRunChallenges: Set<String>)
data class DailyBonuses(val rejuvenation: Boolean, val nutrition: Boolean, val dailyChallenge: Boolean)
data class FighterStats(val health: Int, val armor: Int, val attack: Int, val stamina: Int)
data class Derived(val stats: FighterStats, val energy: Int, val energyCap: Int)

sealed interface PoolInput {
    data class Tournament(val reps: RepCounts) : PoolInput
    data class Duel(val reps: RepCounts) : PoolInput
    data class Lifetime(val reps: RepCounts, val runs: RunTotals, val bonuses: DailyBonuses) : PoolInput
    data class CampaignDay(val reps: RepCounts, val runs: RunTotals, val bonuses: DailyBonuses) : PoolInput
}

sealed interface ConversionResult {
    data class Ok(val d: Derived) : ConversionResult
    data class Rejected(val reason: String) : ConversionResult
}

object StatConverter {
    fun derive(input: PoolInput, table: ConversionTable): ConversionResult
}
```

`derive` validates the table first (Req 4.9, 4.11). It then computes:
1. **Verified stats.** For each exercise, `floor(count * multiplier)` is added to the stat that the table assigns to that exercise. Energy is `floor(totalReps * energyPerRep)`. Values use fixed-point rationals.
2. **Stamina** (Lifetime and CampaignDay only): `min(staminaCap, floor(verifiedMeters * staminaPerKm / 1000) + runChallengeBonus * completed)` (Req 17.10, 17.11).
3. **Energy cap.** `energyCap = baseEnergyCap + floor(stamina * energyCapPerStamina)` for Lifetime and CampaignDay. Tournament and Duel use `baseEnergyCap` (Req 10.10, 20.3).
4. **Bonuses** (Lifetime and CampaignDay only). Rejuvenation adds `floor(health * rejuvenationHealthPct / 100)`. The Nutrition_Bonus adds the configured percentages to attack and armor. The combined Self_Reported addition to each stat is limited to `floor(verifiedStat * selfReportedCapFraction)`, and the fraction must be below 1 (Req 4.10, 4.11). The Challenge_Bonus is verified-derived and is added after the cap.
5. **Caps and rounding** (Req 4.6).

Tournament and Duel inputs have no field for runs or bonuses, so they cannot be included by mistake. Because inputs are counts and flags, the result is independent of order and timestamps (Req 4.5). Unverified records are removed in `verifiedOnly(records)` before counting.

`caterpillarScale(energy, cap, minSize, maxSize)` maps energy linearly onto the size range (Req 4.7).

### Combat_Engine (`core`)

```kotlin
class CombatEngine(private val table: CombatTable) {
    fun newMatch(a: FighterInit, b: FighterInit, settings: MatchSettings): MatchState
    fun step(state: MatchState, inputs: Map<Side, List<Action>>): StepResult   // pure, deterministic
}
sealed interface Action { Move(dir), Punch, Kick, Combo, BlockStart, BlockEnd }
```

`step` is a pure function of `(state, inputs)` and advances one tick. Within a tick it processes, in order:
1. **Energy gating.** For each attack or block action, if `energy < cost` the action is rejected, energy is unchanged, and an `InsufficientEnergy` event is emitted (1 s indicator). A combo is checked against its whole cost before starting, with no partial deduction (Req 7.7). Otherwise the cost is deducted once at the action start.
2. **Movement** at `table.moveSpeed`, clamped to `[0, arenaWidth]` (Req 6.3). Moving is always allowed, even at zero energy (Req 7.4).
3. **Attack resolution.** When an attack's hit frame overlaps the opponent's hurtbox, damage is `max(1, ceil(base * (100 - blockPct) / 100 [if blocking]) - armor)`. Health is clamped at 0 (Req 6.5, 6.6).
4. **Round end.** Health 0 ends the round for the opponent. Timer 0 compares health: higher wins, equal starts sudden death (no timer, first to 0 health loses) (Req 6.7 to 6.11).
5. **Match end.** When a Fighter reaches `roundsToWin`, the Match ends and the result carries each Fighter's remaining energy (Req 7.6).

Block cost is charged once when the block is raised. Holding it costs nothing more. This keeps the "deduct exactly once per action" rule simple.

### Combat_Engine Stage mode (Mode 4, Req 6.13 to 6.15, 20)

```kotlin
class StageEngine(private val table: CombatTable, private val stage: StageDef, private val enemies: EnemyCatalog) {
    fun newStage(player: FighterInit, seed: Long): StageState
    fun step(state: StageState, inputs: List<Action>): StageStepResult   // pure, deterministic
}
data class StageState(
    val tick: Long, val cameraX: Int, val player: FighterState, val enemies: List<EnemyState>,
    val nextWave: Int, val rng: SplitMix64State, val phase: StagePhase,   // RUNNING | PAUSED | COMPLETED | FAILED | ENERGY_EXHAUSTED
    val events: List<CombatEvent>
)
```

- `StageEngine` reuses the Match step functions for energy gating, movement, damage and blocking (Req 6.5, 6.6, 7). Enemies have health, armor and actions from `enemies.json`.
- **Scrolling.** `cameraX` follows the player so the player stays inside the configured central scroll region. Stage bounds clamp movement (Req 6.3, 6.13).
- **Waves.** When the player reaches a wave's trigger position, its enemies spawn, up to `maxSimultaneousEnemies`, and a scroll lock holds `cameraX` until every enemy of the wave is defeated (Req 20.6).
- **Enemy AI.** `EnemyAi.decide(enemy, player, rng)` picks approach, attack, block or retreat with weights from the enemy definition. The RNG is a `SplitMix64` state carried inside `StageState`, seeded at Stage start, so the same seed and inputs always give the same result (Req 6.15).
- **No recharge.** No code path in `StageEngine` increases player energy (Req 20.5).
- **End states.** All waves defeated and the player at `stage.endX` gives `COMPLETED`. Player health 0 gives `FAILED`. Energy 0 with enemies alive gives `ENERGY_EXHAUSTED`, which the UI turns into the exhausted prompt (Req 20.7 to 20.9). `PAUSED` makes `step` a no-op (Req 20.10).

### CampaignRunner and sync (client, Req 20)

- `StageUnlock.next(progress, dayActivity, rules)` unlocks at most one Stage per Calendar_Day, and only when the day's Qualifying_Activity meets the unlock requirement and the highest unlocked Stage is completed (Req 20.2).
- At Stage start, `CampaignRunner` derives the `CampaignDay` pool from verified records on the device (outbox and synced) through `StatConverter`. It subtracts the energy already spent today and runs `StageEngine` at 30 Hz with a fresh seed from `SecureRandom`. The seed is stored with the result.
- Each `StageResult` (Stage id, seed, input log, Calendar_Day, energy spent, outcome, ids of the records used) is stored in Room and synced by WorkManager.
- **Server `CampaignSync`** re-derives the Daily_Activity_Pool from the Workout_Ledger. It replays the input log with the stored seed through the same `StageEngine` and accepts the completion only if the replay reaches the same outcome with the server-derived pool. If any record the result used was rejected, it revokes the completion and returns the reason (Req 20.12, 20.13).

### Input mapping (Req 6.12)

The Versus_Style touch overlay (d-pad and four buttons), the Campaign_Style keypad overlay (a 3x4 phone-keypad grid: 4 and 6 move, 2 punch, 8 kick, 5 combo, 0 block, as set in `controls.json`), and a hardware keyboard all map into the same `Action` type before reaching the engine, so behavior cannot diverge by input method (Req 6.12, 8.10).

### PixelRenderer (client, Req 8)

- Art is HD 2D: Arenas are 2400x1080, Fighter strips are rows of 512x512 cells with feet at y 470 and the body centered at x 256, effect strips use 640x512 cells, and portraits are 256x256. Bitmaps are decoded at full size into GPU memory.
- The Arena is scaled to cover the screen without stretching, cropping evenly at the edges. One engine unit along the floor is `arenaWidthPx / combat.arenaWidth` Arena pixels, and Fighters stand at Arena y 900.
- Drawing uses filtered bitmap scaling. The HUD is drawn at screen resolution on top, sized from the screen height.
- The fight is fullscreen: system bars hidden with swipe-to-reveal, drawing into the display cutout, landscape only.
- Missing assets: `AssetLoader.loadAll(manifest)` loads every asset a Match or Stage needs before it starts, and returns `AssetLoadResult.Failed(assetName)` on the first failure. The screen then shows the named error with a retry action, and the Match or Stage is not started. No placeholder sprite exists (Req 8.8). For an online Match, the client loads assets before it reports ready to `MatchHost`.
- **Versus_Style** (Modes 1 to 3, Req 8.2 to 8.5): portraits in both top corners, magenta health bars across the top of the screen, the round counter and timer centered, and a mountain or temple Arena background.
- **Campaign_Style** (Mode 4, Req 8.9 to 8.11): a decorated HUD frame in the top-left with the emblem, a green health bar, a blue energy bar and an orb counter that shows the Energy_Pool as a whole number. The Versus_Style HUD shows each Fighter's Energy_Pool under its health bar, which covers Req 7.5 in both styles. The Stage background uses parallax layers scrolled by `cameraX`, and the keypad overlay sits at the bottom. Both styles share the HD art sizes and fullscreen cover scaling.
- Loop: fixed 30 Hz simulation step and render on a `Choreographer` callback. Frame timings are recorded for the 30 fps check.
- Hatching: a sprite-sheet animation of 3 to 5 s with an always-visible skip control. A `MatchStarter` guards start with an atomic flag so repeated skips start the Match once (Req 5.6).

### Matchmaking_Service (server)

| Part | Responsibility |
|---|---|
| `RankedQueue` | Holds waiting players with rating, enqueue time and `energyPool` snapshot taken at pairing. `pair()` picks the smallest absolute rating difference, with the longest wait breaking ties (Req 10.2). |
| `MatchHost` | Runs one `CombatEngine` per match on a 30 Hz scheduler. Validates inputs against `CombatTable`, rejects invalid ones with `InputRejected` (Req 13.7), buffers disconnected players for 30 s, and ends the match on timeout (Req 13.4 to 13.6). |
| `RatingService` | Applies the rating formula after ranked matches. |
| `TournamentManager` | Creates tournaments, validates the window, locks pools, builds and advances the bracket, handles no-shows. |
| `DuelManager` | Validates the sprint timer, sends invitations, tracks acceptance, synchronizes starts, handles reconnect windows and draws. |

Stats and energy are read from the Workout_Ledger on the server when a match is created. Any `stats` or `energy` field in a client message makes the message invalid: it is rejected, the match state is untouched and the server uses its own values (Req 13.8).

### Rating formula (Req 10.3)

Elo with K = 32. Starting rating is 1000.
`E_a = 1 / (1 + 10^((R_b - R_a)/400))`, `R_a' = max(0, round_half_up(R_a + 32 * (S_a - E_a)))`, where `S_a` is 1 for a win and 0 for a loss. Ratings are stored as whole numbers of at least 0.

### Leaderboard (Req 10.4, 10.5)

SQL ordering `ORDER BY rating DESC, reached_at ASC`, where `reached_at` is set to the time the player's rating last changed to its current value. The ranked match result transaction updates both ratings and the leaderboard view together, so the 10 s budget is met by construction.

### Tournament flow (Req 9)

```mermaid
stateDiagram-v2
  [*] --> Created: window valid
  Created --> Logging: start time reached
  Logging --> Locked: end time reached
  Locked --> Cancelled: fewer than 2 players with energy > 0
  Locked --> Bracket: 2+ players
  Bracket --> Bracket: match resolved, loser eliminated
  Bracket --> Complete: one player left
  Cancelled --> [*]
  Complete --> [*]
```

`BracketBuilder` takes enrolled players with `energy > 0`, seeds by energy (ties broken by player id for determinism) and produces rounds. Health and energy carry between matches by writing each Fighter's end-of-match values back to the bracket entry. A no-show past 120 s awards the match to the opponent; two no-shows eliminate both.

### Duel flow (Req 11)

`SprintTimerValidator.validate(seconds)` accepts only `60 <= s <= 86400` with `s % 60 == 0`. Duel Reps are written to the ledger with `scope = DUEL`. Tournament and lifetime derivations filter to `scope != DUEL` (Req 11.13). Stats for the duel are derived only from Reps with the duel's id. Start synchronization uses a server-issued `startAt` instant sent to both clients, which keeps both within 1 s. After the timer, a 300 s reconnect window applies. If both players have 0 Reps the duel ends as a draw.

### Accounts (Req 12)

`UsernameValidator`: regex `^[A-Za-z0-9_]{3,20}$`, with uniqueness on `lower(username)` (a unique index). Passwords are hashed with Argon2id. Sessions use short-lived access tokens plus refresh tokens that can be revoked per account, so deletion signs out all devices within 60 s. Deletion enqueues a job with a `scheduled_deletion_at` date at most 30 days out and revokes all tokens at once. Sign-in loads ledger totals, rating and enrollments in one call with a 5 s client timeout. A failure shows an error with retry and never renders default values.

Only Rep records, Run_Records, Hydration_Entries, Food_Log entries, Stage results and keypoint-free summaries leave the device. Camera frames and landmarks are never serialized in any network DTO (Req 12.7). The `protocol` module has no type that can carry them. Run routes are stored only inside their Run_Record. Deleting a Run_Record deletes its route, and account deletion removes all activity records (Req 12.6, 12.8). Each profile stores an IANA time zone that defines the Calendar_Day for every daily rule (Req 12.9).

### Fitness_Dashboard, goals, Streak and history (Req 14, 16)

- `feature-fitness` reads a `DaySummary` per Calendar_Day from the `data` repositories. The summary merges server-confirmed records with outbox records, and each record carries a `syncState` so pending items are labeled (Req 14.10).
- Updates come from Room `Flow`s, so a saved record appears on the dashboard within one emission, well under 5 s (Req 14.3).
- `StreakCalculator.streak(days, today)` in `core` counts consecutive Calendar_Days with Qualifying_Activity, ending today or yesterday (Req 14.6).
- `GoalValidator` checks each goal against the ranges in `goals.json` (Req 14.7, 14.8).
- The history screen lists per-day totals from `DaySummary` (Req 16.1). Selecting a day opens its sessions, runs, Hydration_Entries and Food_Log entries from the same repositories (Req 16.3).
- History charts aggregate by Calendar_Day, ISO week and calendar month with `HistoryAggregator` in `core`, using the profile time zone (Req 16.2). Unverified runs are excluded from distance totals and labeled (Req 16.5).
- **Load failures** produce a `UiState.Error(retry)` with no numbers. There is no default `DaySummary` value in code (Req 14.9, 16.6).

### Workout library, Workout_Plans and Daily_Challenge (Req 15)

- The library is built from `form-rules.json` (exercise metadata) and `workout-plans.json`.
- `WorkoutPlanRunner` advances on the target Rep count or Hold_Time, and a skip moves on while keeping the Reps already verified (Req 15.3, 15.4).
- `ChallengeRotation.forDate(date, rules)` in `core` is a pure function. It seeds a `SplitMix64` from the epoch day and draws exercises from the configured pool. If the result has the same exercise set as `forDate(date - 1)`, it draws again with the next seed. The same date and configuration therefore always give the same challenge, and consecutive days never match (Req 15.5, 15.6).
- Completion is evaluated from Camera_Verified Reps of that Calendar_Day only (Req 15.7, 15.8).

### Run_Tracker (Req 17)

- **Recording.** A foreground service of type `location` requests fused updates at high accuracy. The update interval comes from `activity.json` (default 1 s, minimum 1 s). The service also listens to `TYPE_STEP_COUNTER` and posts an ongoing notification with time and distance (Req 17.3, 17.4).
- **Permissions.** `ACCESS_FINE_LOCATION`, `ACTIVITY_RECOGNITION` (API 29+) and `POST_NOTIFICATIONS` (API 33+) are requested before the run starts. A denied location permission blocks the run and offers settings (Req 17.1, 17.2).
- **Plausibility.** `RunPlausibility.evaluate(fixes, steps, limits)` in `core` is a pure function, run on the client for live feedback and again on the server, whose result is final (Req 13.9). It:
  - drops segments faster than `maxRunSpeedMps` from the distance and marks them (Req 17.6)
  - marks the run unverified if any fix is a mock location (`Location.isMock` on API 31+, `isFromMockProvider` below), carried as a per-fix flag (Req 17.7)
  - marks the run unverified if steps per meter fall outside `[minStepsPerMeter, maxStepsPerMeter]` (Req 17.8)
  - adds no distance across gaps longer than 10 s and records the gap (Req 17.9)
- **Records.** A Run_Record holds an encoded polyline of the accepted fixes. It is stored in the Room outbox and submitted with the same retry rules as Rep records (Req 17.5, 17.12).
- **Map.** Route drawing uses Maps Compose (`GoogleMap` with a `Polyline`). The Maps SDK for Android key is supplied at build time from the `MAPS_API_KEY` environment variable or an untracked `secrets.properties` through a manifest placeholder, and is restricted in Google Cloud to the app package and signing certificate. A Maps key ships inside every APK by design, so the restriction is what protects it. If the map fails to load, recording and the numbers continue and a map-unavailable indicator is shown (Req 17.14).
- **Run_Challenges** come from `run-challenges.json` and are evaluated over Verified_Runs in their time window (Req 17.11).
- **Health Connect** steps are shown as Self_Reported on the dashboard and never enter `RunTotals` (Req 17.13).

### Hydration tracker (Req 18)

- `Hydration_Entry` amounts are stored in milliliters. The display unit (fl oz or ml) is a profile setting, with conversion at 29.5735 ml per US fl oz.
- `activity.json` holds the Hydration_Target range, the default target (100 fl oz) and the maximum single entry (Req 18.1, 18.3).
- **Reminders.** A WorkManager periodic job checks the interval and active hours and posts a notification while the day's total is below the target (Req 18.5, 18.6).
- **Rejuvenation.** `DailyBonusEvaluator.rejuvenation(entries, target)` decides whether the target is met. A met flag that turns false after an edit or deletion affects only Matches and Stages started afterwards, because pools are derived at start time (Req 18.7, 18.8).
- Health Connect hydration records are imported with `source = HEALTH_CONNECT`, deduplicated by Health Connect record id, and labeled Self_Reported (Req 18.10).

### Food_Log and Nutrition_Proxy (Req 19)

- **Barcode.** The ML Kit barcode scanner uses the bundled model, so it works offline for decoding (formats EAN-13, EAN-8, UPC-A, UPC-E). The Open Food Facts product endpoint (`/api/v2/product/{barcode}`) is called from the client with a descriptive `User-Agent`, as Open Food Facts asks of API users (Req 19.1 to 19.3).
- **Search.** `GET /nutrition/search?q=` on the KingMoth_Server is the Nutrition_Proxy. It asks the Gemini API, under a JSON response schema, for matching foods with calories and macros per 100 g and a typical serving weight. The key is read from Google Secret Manager at startup, so it is never in the APK. USDA FoodData Central is not used (user decision: AI estimates are accurate enough for the game). The proxy rate-limits per account and returns only name, serving and nutrients (Req 19.4).
- **Failures.** A 10 s timeout or an error gives an error state with retry and no nutrient numbers. Manual entry is offered and saved with `source = MANUAL` (Req 19.6, 19.7).
- `NutrientMath.scale(per100g, grams)` scales nutrients to the eaten amount (Req 19.5).
- `DailyBonusEvaluator.nutrition(entries, goals, tolerances)` decides the Nutrition_Bonus. Its revoke behavior matches Rejuvenation (Req 19.9, 19.10).
- **Photo recognition** (Req 19.12 to 19.15). `POST /nutrition/photo` takes one JPEG (resized on the device to at most 1024 px on the long side, at most 1 MB).
  - The server sends it to the Gemini API `generateContent` endpoint with a JSON response schema: a list of `{name, estimatedGrams}`. The model id (default `gemini-4-hydrogen`) is environment configuration, and the API key is read from Secret Manager.
  - Gemini returns each food with calories and macros per 100 g and an estimated weight, under the same JSON response schema as search. Entries with a missing or negative value are dropped.
  - An empty result produces "no food recognized".
  - The photo is held in memory only for the request and never written to storage or logs (Req 12.10).
  - The client shows the candidates for the player to confirm, edit or remove, and saves only confirmed foods (Req 19.13).

## Data Models

### Client

```kotlin
data class VerifiedRep(
    val recordId: UUID, val exercise: Exercise, val timestamp: Instant, val verified: Boolean = true
)
data class RepRecordSet(
    val setId: UUID, val sessionId: UUID, val scope: RepScope,        // LIFETIME | TOURNAMENT | DUEL
    val scopeRef: String?, val records: List<VerifiedRep>,
    val attempts: Int, val state: SubmitState                          // PENDING | ACCEPTED | NEEDS_MANUAL_RESUBMIT
)
data class LocationFix(val tMs: Long, val lat: Double, val lon: Double, val accuracyM: Float, val isMock: Boolean)
data class RunRecord(
    val recordId: UUID, val start: Instant, val end: Instant, val distanceM: Long, val durationS: Long,
    val avgPaceSPerKm: Int, val steps: Int, val routePolyline: String,
    val excludedSegments: List<IntRange>, val status: RunStatus                // VERIFIED | UNVERIFIED(reason)
)
data class HydrationEntry(val recordId: UUID, val ts: Instant, val ml: Int, val source: EntrySource)  // APP | HEALTH_CONNECT
data class FoodLogEntry(
    val recordId: UUID, val ts: Instant, val meal: MealType, val name: String, val grams: Int,
    val kcal: Int, val proteinG: Int, val carbsG: Int, val fatG: Int,
    val otherNutrients: Map<String, Double>, val source: FoodSource                // OPEN_FOOD_FACTS | GEMINI | MANUAL
)
data class StageResult(
    val resultId: UUID, val stageId: String, val day: LocalDate, val seed: Long, val inputLog: ByteArray,
    val energySpent: Int, val outcome: StageOutcome, val usedRecordIds: Set<UUID>, val sync: SyncState
)
```

Every record type carries a client-generated UUID, so ledger deduplication and outbox retry work the same way for all of them (Req 13.11).

### Shared tables (`core`)

```kotlin
data class ExerciseConversion(val stat: Stat, val perRep: Rational)        // Stat = HEALTH | ARMOR | ATTACK
data class ConversionTable(
    val exercises: Map<Exercise, ExerciseConversion>,                         // must cover every Supported_Exercise
    val energyPerRep: Rational,
    val staminaPerKm: Rational, val runChallengeStamina: Int, val energyCapPerStamina: Rational,
    val rejuvenationHealthPct: Int, val nutritionAttackPct: Int, val nutritionArmorPct: Int,
    val selfReportedCapFraction: Rational,                                    // must be < 1
    val dailyChallengeBonus: FighterStats,
    val healthCap: Int, val armorCap: Int, val attackCap: Int, val staminaCap: Int, val baseEnergyCap: Int
)
data class ActionDef(val energyCost: Int, val damage: Int, val startupTicks: Int, val activeTicks: Int, val recoveryTicks: Int)
data class CombatTable(
    val arenaWidth: Int, val moveSpeedPerTick: Int, val blockReductionPct: Int,
    val punch: ActionDef, val kick: ActionDef, val combo: ActionDef, val block: ActionDef,
    val roundSeconds: Int, val roundsToWin: Int
)
```

Default values (tunable data, not code):

| Item | Default |
|---|---|
| health per Rep: squat / lunge / jumping jack / high knees | 2 / 2 / 1/2 / 1/2 (health cap 200) |
| attack per Rep: pushup / burpee / mountain climber | 1/2 / 1 / 1/4 (attack cap 50) |
| armor per Rep: plank / wall sit / situp | 1/3 / 1/3 / 1/4 (armor cap 20) |
| energyPerRep | 3 (base energy cap 600) |
| staminaPerKm / runChallengeStamina / staminaCap | 5 / 10 / 100 |
| energyCapPerStamina | 3 (so full Stamina raises the cap from 600 to 900) |
| rejuvenationHealthPct | 10 |
| nutritionAttackPct / nutritionArmorPct | 5 / 5 |
| selfReportedCapFraction | 3/20 (15% of the verified stat) |
| dailyChallengeBonus | +5 health, +2 attack, +1 armor, +0 Stamina |
| Hydration_Target range / default / max single entry | 32 to 200 fl oz / 100 fl oz / 64 fl oz |
| maxRunSpeedMps / steps per meter range | 7.0 / 0.6 to 2.0 |
| Stage unlock requirement | Qualifying_Activity with at least 30 Camera_Verified Reps or 1 km of Verified_Runs that day |
| maxSimultaneousEnemies | 3 |
| arenaWidth | 240 px |
| moveSpeedPerTick | 2 px |
| blockReductionPct | 50 |
| punch / kick / combo / block energy | 2 / 4 / 8 / 2 |
| punch / kick / combo damage (before attack stat) | 6 / 10 / 22 |
| roundSeconds / roundsToWin | 60 / 2 |

The fight damage formula adds the attacker's attack stat: `base = actionDamage + fighter.attack`.

### Combat state

```kotlin
data class FighterState(
    val side: Side, val x: Int, val facing: Dir, val health: Int, val maxHealth: Int,
    val armor: Int, val attack: Int, val energy: Int, val startEnergy: Int,
    val action: ActionPhase?, val blocking: Boolean
)
data class MatchState(
    val tick: Long, val round: Int, val roundsToWin: Int, val roundTicksLeft: Int?,   // null in sudden death
    val a: FighterState, val b: FighterState, val roundWins: Pair<Int, Int>,
    val phase: Phase,                                                                  // ROUND | ROUND_END | SUDDEN_DEATH | MATCH_END
    val events: List<CombatEvent>
)
data class MatchResult(val winner: Side, val remainingEnergyA: Int, val remainingEnergyB: Int, val roundWins: Pair<Int, Int>)
```

### Server tables (PostgreSQL)

| Table | Key columns |
|---|---|
| `accounts` | `id`, `username`, `username_lower` (unique), `password_hash`, `deletion_scheduled_at` |
| `rep_records` | `record_id` (PK, UUID), `account_id`, `exercise`, `ts`, `scope` (LIFETIME, TOURNAMENT, DUEL), `scope_ref`, `verified` |
| `ratings` | `account_id`, `rating`, `reached_at` |
| `tournaments` | `id`, `window_start`, `window_end`, `state` (check `window_end > window_start`) |
| `tournament_entries` | `tournament_id`, `account_id`, `energy`, `health`, `armor`, `attack`, `locked`, `eliminated` |
| `matches` | `id`, `kind`, `state_snapshot`, `p1`, `p2`, `result` |
| `duels` | `id`, `p1`, `p2`, `sprint_seconds`, `invited_at`, `accepted_at`, `start_at`, `end_at`, `state` |
| `profiles` | `account_id`, `time_zone`, `unit_pref`, goals (JSON validated against `goals.json` ranges), reminder settings |
| `run_records` | `record_id` (PK, UUID), `account_id`, `start_ts`, `end_ts`, `distance_m` (server computed), `steps`, `route_polyline`, `status` (server computed), `reason` |
| `hydration_entries` | `record_id` (PK, UUID), `account_id`, `ts`, `ml`, `source`, `external_id` (unique per account when from Health Connect) |
| `food_log_entries` | `record_id` (PK, UUID), `account_id`, `ts`, `meal`, `name`, `grams`, `kcal`, `protein_g`, `carbs_g`, `fat_g`, `other_nutrients` (JSONB), `source` |
| `campaign_progress` | `account_id`, `stage_id`, `state` (LOCKED, UNLOCKED, COMPLETED, REVOKED), `unlocked_day`, `completed_result_id` |
| `stage_results` | `result_id` (PK), `account_id`, `stage_id`, `day`, `seed`, `input_log`, `energy_spent`, `outcome`, `used_record_ids`, `server_verdict`, `reason` |

All daily rules (bonuses, Streak, Daily_Challenge, Stage unlock) are computed on read from these tables with the account's `time_zone`. No derived stat is stored as a client-writable column.

### Wire protocol (`protocol`)

`ClientMsg`: `Input(seq, action)`, `Resume(matchId, token)`. `ServerMsg`: `Snapshot(tick, MatchState)`, `InputRejected(seq, reason)`, `MatchEnded(MatchResult)`, `OpponentReps(count)`. No message type contains stats, energy or keypoints on the client-to-server side. Unknown or extra fields cause the message to be rejected.

REST endpoints added for the fitness features:

| Endpoint | Purpose |
|---|---|
| `POST /runs` | Batch of Run_Records with fixes and steps. The server computes distance and status. A client `status` or `distanceM` field is rejected (Req 13.9). |
| `POST /hydration`, `PUT /hydration/{id}`, `DELETE /hydration/{id}` | Hydration_Entries (idempotent on `recordId`) |
| `POST /food`, `PUT /food/{id}`, `DELETE /food/{id}` | Food_Log entries (idempotent on `recordId`) |
| `GET /nutrition/search?q=` | Nutrition_Proxy: Gemini returns matching foods with nutrients |
| `POST /nutrition/photo` | Nutrition_Proxy: Gemini identifies foods in a Food_Photo and supplies their nutrients. The photo is not stored. |
| `GET /days/{date}` and `GET /history?from=&to=&bucket=day\|week\|month` | DaySummary and aggregated history |
| `GET /stats?scope=lifetime\|campaign-day` | Server-derived Fighter_Stats, Stamina and Energy_Pool. Never accepted from the client (Req 13.10). |
| `POST /campaign/results` | Stage results for replay verification (Req 20.12, 20.13) |
| `PUT /profile` | Time zone, units, goals, reminders, validated with `GoalValidator` |

## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system-essentially, a formal statement about what the system should do. Properties serve as the bridge between human-readable specifications and machine-verifiable correctness guarantees.*

These properties target the pure logic in `core`, the `FormVerifier` state machine, the `RepOutbox` state machine, and the server decision functions. Camera, rendering, timing and infrastructure criteria are covered in the Testing Strategy by other test types.

### Property 1: Stat derivation formula

For any verified Rep counts and any valid conversion table, `derive` returns, for each stat, the sum over exercises assigned to that stat of floor(count x multiplier), and energy from the total Rep count, each capped and rounded down. For empty counts, every value is 0. When the input contains unverified Reps, the result equals the result computed from only the verified Reps.

**Validates: Requirements 4.1, 4.2, 4.3, 4.4, 4.6**

### Property 2: Stat derivation is order and time independent

For any set of verified Rep records and any permutation or re-timestamping of that set, `derive` returns identical Fighter_Stats and Energy_Pool.

**Validates: Requirements 4.5**

### Property 3: Invalid conversion table is rejected

For any conversion table that is absent or has a missing or negative multiplier, rate or cap, `derive` returns `Rejected` and the previously held stats and energy are unchanged.

**Validates: Requirements 4.9, 4.11**

### Property 4: Caterpillar size is monotone and bounded

For any energy value from 0 to the cap, `caterpillarScale` returns a size between minSize and maxSize, equal to minSize at 0 and maxSize at the cap, and never decreasing as energy increases.

**Validates: Requirements 4.7**

### Property 5: Zero-health fighter cannot enter a Match

For any Fighter_Stats value, Match or Stage entry is permitted if and only if health is greater than 0, and a refused entry leaves the stats unchanged.

**Validates: Requirements 4.8**

### Property 6: Scope and window filtering of Rep pools

For any set of Rep records with scopes, timestamps and verification flags, and any window, the Tournament pool counts exactly the verified, non-Duel Reps of the enrolled player whose timestamp lies in the window. The lifetime pool counts exactly the verified non-Duel Reps. The Duel pool counts exactly the verified Reps tagged with that Duel, with timestamps up to the sprint end. Reps applied after a lock leave the locked pool unchanged.

**Validates: Requirements 9.4, 9.5, 10.1, 11.6, 11.8, 11.13**

### Property 7: Plank hold model

For any Hold_Exercise and any sequence of timed frames that alternate between in-tolerance and out-of-tolerance joint angles, the Hold_Time equals the total in-tolerance time, is unchanged while out of tolerance, resumes from the retained value, and the Rep count equals floor(Hold_Time / Hold_Rep_Interval).

**Validates: Requirements 2.4, 2.5, 2.6, 2.7, 2.19, 2.20**

### Property 8: Movement cycle counting

For any Cycle_Exercise and any generated cycle whose phases occur in the configured order, whose joint angles all meet the thresholds and whose duration is at least the minimum, exactly one Rep is counted. For any cycle in which at least one threshold fails, the Rep count is unchanged and the emitted fault names a failed threshold. For any cycle shorter than the minimum duration, the Rep is rejected with a too-fast reason.

For alternating exercises, each completed side or left and right pair counts as the rule file declares.

**Validates: Requirements 2.2, 2.3, 2.11, 2.12, 2.13, 2.14, 2.15, 2.16, 2.17, 2.18, 3.2**

### Property 9: Interruptions preserve counters

For any tracker state and any interruption of more than 2 s with no detected body, or any camera gap of more than 3 s, counting is paused or stopped, and the Rep count and Hold_Time afterwards equal the values at the start of the interruption.

**Validates: Requirements 1.7, 2.10**

### Property 10: Reposition prompt follows keypoint availability

For any sequence of frames with timestamps and required-keypoint availability, the reposition prompt is shown if and only if the required keypoints have been missing continuously for more than 2 s, and it is cleared within 1 s of availability returning.

**Validates: Requirements 1.5**

### Property 11: Invalid camera source discards later Reps only

For any list of Reps with timestamps and any detection time, the accepted Reps are exactly those before the detection time and every later Rep is rejected.

**Validates: Requirements 3.1**

### Property 12: Closest person is tracked

For any set of detected poses with different torso sizes, the tracked pose is the one with the largest torso size, and Rep counting uses only that pose.

**Validates: Requirements 3.3**

### Property 13: Exercise selection resets counters

For any prior tracker state and any selected Supported_Exercise, selecting it sets the Rep count and Hold_Time to 0.

**Validates: Requirements 2.1**

### Property 14: Rep records are well formed

For any Workout_Session that produces verified Reps, every submitted record has a non-empty exercise type, a timestamp, and a record identifier distinct from every other record identifier in the set.

**Validates: Requirements 3.4**

### Property 15: Ledger deduplication

For any sequence of record submissions that may contain repeated identifiers, the ledger contains exactly one record per identifier, equal to the first one accepted, and each repeated submission returns an already-accepted response.

**Validates: Requirements 3.6**

### Property 16: Outbox retry state machine

For any pattern of submission failures and successes, a record set is kept unmodified until confirmed, no more than 5 attempts are made, a confirmation ends retries, and after 5 failures the state is `NEEDS_MANUAL_RESUBMIT`.

**Validates: Requirements 3.5, 3.7**

### Property 17: Movement stays inside the Arena

For any starting position and any sequence of move inputs, a Fighter's position is always within [0, arenaWidth], and each unblocked move changes the position by exactly the move speed in the input direction.

**Validates: Requirements 6.2, 6.3**

### Property 18: Damage formula

For any attack damage, armor value and blocking state, the health reduction is max(1, reducedDamage - armor), where reducedDamage applies the block percentage to the damage first when blocking. The resulting health is never below 0.

**Validates: Requirements 6.5, 6.6**

### Property 19: Round outcome

For any pair of health values when a round ends, health 0 for one Fighter awards the round to the other within 1 s, a timer expiry with unequal health awards it to the higher one, and a timer expiry with equal health awards it to neither and starts sudden death, which ends when either Fighter reaches health 0.

**Validates: Requirements 6.7, 6.9, 6.10, 6.11**

### Property 20: Match ends at rounds-to-win

For any sequence of round winners, the Match ends exactly when one Fighter first reaches `roundsToWin` and reports that Fighter as winner.

**Validates: Requirements 6.8**

### Property 21: Input method equivalence

For any action, the touch input mapping and the keyboard input mapping produce equal `Action` values, and an engine fed either yields equal states.

**Validates: Requirements 6.12**

### Property 22: Energy accounting

For any starting energy and any sequence of actions, an action is accepted if and only if energy is at least its cost, an accepted action reduces energy by exactly its cost once (a combo by its full cost), a rejected action leaves energy unchanged, movement is always accepted, and at zero energy every punch, kick, combo and block is rejected.

**Validates: Requirements 7.1, 7.3, 7.4, 7.7**

### Property 23: Energy bounds and result

For any Match driven by a generated action sequence, each Fighter's energy is never above its starting value or below 0 at any tick, and the energy recorded in the Match result equals the final energy in the state.

**Validates: Requirements 7.2, 7.6**

### Property 24: Pixel scaling

For any screen size at least as large as the internal resolution, `PixelScaler.layout` returns an integer scale factor of at least 1, a destination rectangle of exactly (internalW x s) by (internalH x s) that fits the screen, and bars that fill the remainder symmetrically.

**Validates: Requirements 8.6**

### Property 25: Versus_Style HUD layout and health bar fill

For any health and maximum health, the filled width equals the proportion health / maxHealth of the bar width within 1 px. For any layout, both portraits and health bars lie in the top 20% of the screen height, Player 1 on the left half and Player 2 on the right half, and the round counter and timer are centered between the bars.

**Validates: Requirements 8.2, 8.3**

### Property 26: Hatching starts the Match once

For any sequence of skip selections and animation-finished events, the Match start is triggered exactly once.

**Validates: Requirements 5.6**

### Property 27: Tournament window validation

For any pair of start and end times, tournament creation succeeds if and only if end is later than start, and a rejected creation creates no Tournament.

**Validates: Requirements 9.1, 9.2**

### Property 28: Bracket construction

For any set of enrolled players with energy pools, the Survival_Bracket contains exactly the players with energy greater than 0. If fewer than 2 such players exist, the Tournament is cancelled and no bracket is built.

**Validates: Requirements 9.6, 9.7**

### Property 29: Bracket progression

For any bracket and any sequence of match results, each loser is eliminated and never appears in a later Match, each winner's remaining health and energy are carried into its next Match unchanged, and the process ends with exactly one winner.

**Validates: Requirements 9.8, 9.9, 9.10**

### Property 30: No-show resolution

For any pair of join times for a scheduled Match, a player who joins within 120 s while the other does not wins the Match, and if neither joins within 120 s both are eliminated.

**Validates: Requirements 9.11, 9.12**

### Property 31: Ranked pairing

For any queue of waiting players and any requester, the chosen opponent has the smallest absolute rating difference, with ties broken by the longest wait.

**Validates: Requirements 10.2**

### Property 32: Rating update

For any two ratings of at least 0 and any win or loss result, both new ratings are whole numbers of at least 0 and match the Elo formula with K = 32, with the winner's rating not decreasing and the loser's rating not increasing.

**Validates: Requirements 10.3**

### Property 33: Leaderboard ordering

For any set of players with ratings and times reached, the Leaderboard is sorted by descending rating, and players with equal ratings are sorted by earlier time reached.

**Validates: Requirements 10.4**

### Property 34: Ranked match starts with full derived energy

For any ledger history, each Fighter's energy at ranked Match start equals the energy derived from the history captured at pairing.

**Validates: Requirements 10.6**

### Property 35: Queue cancellation

For any queue state and any player in it, cancelling removes that player from the queue, leaves other players in place, and leaves the player's rating unchanged.

**Validates: Requirements 10.8**

### Property 36: Sprint timer validation

For any integer number of seconds, the Sprint_Timer is accepted if and only if it is from 60 to 86400 and a multiple of 60.

**Validates: Requirements 11.1, 11.2**

### Property 37: Duel invitation expiry

For any invitation delivery time and acceptance time, the invitation is valid if and only if acceptance occurs within 10 minutes of delivery, and otherwise it is cancelled.

**Validates: Requirements 11.4**

### Property 38: Duel outcome resolution

For any pair of Rep counts and reconnect times, the Duel is a draw when both counts are 0, a player who has not reconnected within 300 s after the sprint end loses to the opponent, and a disconnected player's verified Reps are preserved.

**Validates: Requirements 11.9, 11.10, 11.11**

### Property 39: Username validation and uniqueness

For any string, a username is accepted if and only if it matches 3 to 20 letters, digits or underscores and is unique under case-insensitive comparison. A rejected registration creates no account and the violated rule is identified.

**Validates: Requirements 12.1, 12.2, 12.3**

### Property 40: Disconnect window

For any disconnect time and reconnect time in an online Match, a reconnect within 30 s resumes a state equal to the state preserved at the disconnect, and no reconnect within 30 s ends the Match in favor of the opponent.

**Validates: Requirements 13.4, 13.5, 13.6**

### Property 41: Rejected input leaves state unchanged

For any Match state and any input that violates the combat table, or any client message that contains Fighter_Stats or Energy_Pool values, the Match state after processing equals the state before, the sender receives a rejection indication, and the fighters continue with ledger-derived values.

**Validates: Requirements 13.7, 13.8**

### Property 42: Caterpillar anchor stays beside the body

For any tracked pose with a visible torso and any screen size, `CaterpillarAnchor` returns a point inside the screen, outside the torso bounding box, at the hip height of the pose, and on the side of the body with more free horizontal space.

**Validates: Requirements 1.9**

### Property 43: Camera switch preserves counters

For any tracker state, rebinding to the other camera leaves the Rep count and Hold_Time unchanged.

**Validates: Requirements 1.8**

### Property 44: Every Supported_Exercise has complete rules

For any loaded configuration, every Supported_Exercise has Form_Rules with an orientation, at least one threshold with a named fault, a minimum cycle duration (Cycle_Exercises) or a Hold_Rep_Interval (Hold_Exercises), and an entry in the conversion table. A configuration missing any of these fails to load with an error that names the exercise.

**Validates: Requirements 2.1, 4.3, 15.1, 15.9**

### Property 45: Mode pool isolation

For any set of Rep records, Run_Records, Hydration_Entries, Food_Log entries and bonuses, the Tournament and Duel pools are identical to the pools computed from the Camera_Verified Reps alone, and adding or removing any run, Self_Reported entry or bonus changes neither of them.

**Validates: Requirements 9.13, 11.14, 18.9, 19.11**

### Property 46: Self_Reported effects are capped

For any verified-derived stats and any combination of Rejuvenation and Nutrition_Bonus, the combined Self_Reported addition to each stat is at most floor(verifiedStat x selfReportedCapFraction), and any conversion table with a fraction of 1 or more is rejected.

**Validates: Requirements 4.10, 4.11**

### Property 47: Stamina and energy cap

For any set of Run_Records and completed Run_Challenges, Stamina equals min(staminaCap, floor(verified km x staminaPerKm) + runChallengeStamina x completed), unverified runs contribute nothing, and the Lifetime and CampaignDay energy cap equals baseEnergyCap + floor(Stamina x energyCapPerStamina).

**Validates: Requirements 10.10, 17.10, 17.11, 20.3**

### Property 48: Run plausibility

For any sequence of location fixes and step count, the run distance equals the sum of segments whose speed is at most maxRunSpeedMps and that do not span a gap longer than 10 s. The run is verified if and only if no fix is a mock location and the steps per meter lie inside the configured range. Running the check twice on the same input gives the same result.

**Validates: Requirements 17.6, 17.7, 17.8, 17.9, 13.9**

### Property 49: Daily bonus evaluation and revocation

For any list of Hydration_Entries and target, Rejuvenation is active if and only if the Calendar_Day total is at least the target. For any Food_Log entries, goals and tolerances, the Nutrition_Bonus is active if and only if every goal is met within tolerance. After any edit or deletion, a pool derived afterwards reflects the new state, and a pool derived before is unchanged.

**Validates: Requirements 18.7, 18.8, 19.9, 19.10**

### Property 50: Unit conversion round trip

For any Hydration_Entry amount in milliliters, converting to fluid ounces for display and back gives a value within 1 ml of the original, and the stored value is always milliliters.

**Validates: Requirements 18.1, 18.2**

### Property 51: Daily_Challenge rotation

For any date and rotation configuration, `ChallengeRotation.forDate` returns the same result on every call, and the results for any two consecutive dates have different exercise sets.

**Validates: Requirements 15.5, 15.6**

### Property 52: Daily_Challenge completion

For any Calendar_Day of Camera_Verified Reps and Hold_Time, the Daily_Challenge is complete if and only if every target is met by records of that day, and Reps from other days or other sources never count toward it.

**Validates: Requirements 15.7, 15.8**

### Property 53: Streak

For any set of Calendar_Days with and without Qualifying_Activity and any current date, the Streak equals the length of the run of consecutive qualifying days ending today or yesterday, and is 0 if neither today nor yesterday qualifies.

**Validates: Requirements 14.6**

### Property 54: Goal validation

For any goal kind and value, the goal is accepted if and only if the value is inside the configured range, and a rejected value leaves the previous goal unchanged.

**Validates: Requirements 14.7, 14.8, 18.1, 18.3**

### Property 55: History aggregation

For any set of records with timestamps and any time zone, each day, ISO week and calendar month bucket equals the sum of the records whose local date falls in it, every record falls in exactly one bucket of each kind, and unverified runs add no distance.

**Validates: Requirements 16.2, 16.4, 16.5**

### Property 56: Nutrient scaling

For any per-100 g nutrient values and eaten amount, every scaled nutrient equals the per-100 g value x grams / 100, rounded to the nearest whole unit, and the scaled calories are never negative.

**Validates: Requirements 19.5**

### Property 57: Stage unlock

For any Campaign progress and any sequence of Calendar_Days with activity, at most one Stage unlocks per Calendar_Day, a Stage unlocks only when the previous one is completed and that day meets the unlock requirement, and the unlocked Stages always form a prefix of the Stage order.

**Validates: Requirements 20.1, 20.2**

### Property 58: Stage determinism

For any Stage, seed and input sequence, running `StageEngine` twice gives identical states at every tick. Replaying a stored input log with its seed reproduces the stored outcome.

**Validates: Requirements 6.15, 20.12**

### Property 59: Stage energy and waves

For any Stage run, the player's energy never increases during the Stage, the camera never scrolls past an active Enemy_Wave until all of its enemies are defeated, the number of live enemies never exceeds maxSimultaneousEnemies, and the player stays inside the Stage bounds and the central scroll region.

**Validates: Requirements 6.13, 6.14, 20.5, 20.6**

### Property 60: Stage outcomes and daily energy

For any Stage run, the outcome is COMPLETED exactly when all waves are defeated and the end is reached, FAILED when player health reaches 0, and ENERGY_EXHAUSTED when energy is 0 with enemies alive. After each Stage, the remaining Daily_Activity_Pool energy equals the previous remaining energy minus the energy spent, and a pause leaves the state unchanged.

**Validates: Requirements 20.4, 20.7, 20.8, 20.9, 20.10**

### Property 61: Campaign sync revocation

For any set of Stage results and ledger verdicts, a Stage completion is kept if and only if every record it used was accepted and the server replay gives the same outcome. Every revoked completion carries a reason.

**Validates: Requirements 20.12, 20.13**

### Property 62: Server rejects client-derived values

For any client payload that carries Stamina, a bonus, a run status or a run distance, the server stores its own computed values, and the stored result equals the result for the same payload without those fields.

**Validates: Requirements 13.9, 13.10**

### Property 63: Activity record deduplication

For any sequence of Run_Record, Hydration_Entry and Food_Log submissions with repeated identifiers, the ledger holds exactly one record per identifier, equal to the first one accepted, and every repeat returns already-accepted.

**Validates: Requirements 13.11, 17.12**

## Error Handling

| Condition | Handling |
|---|---|
| Camera permission denied | Do not start the session. Show the required-access message and a button that opens app settings. |
| Camera unavailable, busy, or no frames for more than 3 s | Show a camera error. Keep Rep counts and elapsed time. |
| Landmarker init failure (GPU delegate) | Fall back to the CPU delegate, which is the documented second delegate rather than a silent stand-in. If the CPU delegate also fails, show an error and do not start the session. |
| Frame rate below 15 fps | Log the metric and reduce the analysis resolution. Counting continues. |
| Caterpillar_Model load or render failure | Remove the SceneView_Overlay, show "AR caterpillar unavailable", and keep pose tracking and counting. No substitute model. |
| Ledger submission failure or 10 s timeout | Persist in the outbox. Show a pending notice. Retry on connectivity, at most 5 times. Then offer manual resubmit. Applies to Rep, run, hydration and food records. |
| Duplicate record (server) | Discard it, keep the original, and return `alreadyAccepted`, which the client treats as success. |
| Missing or invalid config file | Startup fails with an error that names the file and field. There are no defaults in code. |
| Invalid conversion table | Reject the conversion, keep existing stats and show "stats could not be calculated". |
| Asset load failure | Do not start the Match or Stage. Show the failed asset name and a retry action. Stats and energy are unchanged. |
| Hatching animation failure | Skip the animation, show the Fighter and start the Match or Stage within 1 s. |
| Invalid input in online Match | Discard, send `InputRejected(seq, reason)`, state unchanged. |
| Client-sent stats, energy, Stamina, bonuses, run status or distance | Reject those values and use server-derived values. |
| Player disconnect in online Match | Hold the state for 30 s, then end the Match in favor of the opponent. |
| Tournament with end not later than start | Return a validation error and create nothing. |
| Fewer than 2 eligible tournament players | Cancel the Tournament and notify enrolled players. |
| No ranked opponent after 60 s | Show a message with keep-waiting and cancel options, and repeat after each further 60 s. |
| Sign-in, dashboard or history load failure or timeout | Show an error with retry. Never show zero, default or sample values. |
| Registration invalid | Reject, create no account, keep other form fields, and name the violated rule. |
| Location permission denied | Do not start the run. Explain and offer settings. |
| Activity recognition denied | Start the run without steps. The run is marked unverified with the reason "no step data", because the step cross-check cannot run. |
| Notification permission denied | The run continues with the foreground notification hidden by the OS. Water reminders are off, with an explanation and a settings action. Tracking stays available. |
| GPS lost for more than 10 s | Show the GPS-lost indicator and add no distance for the gap. |
| Mock location or implausible steps | Mark the run unverified, show the reason, and give no Stamina. |
| Open Food Facts product not found | Show "product not found" and offer text search. |
| Open Food Facts or Nutrition_Proxy error or 10 s timeout | Show an error with retry and no nutrient numbers, and offer manual entry. |
| Gemini key missing from Secret Manager | The server fails startup with a named error. |
| Gemini finds no food | Show "no food recognized" and offer text search and manual entry. |
| Photo request error or 20 s timeout | Show an error with retry and no nutrient numbers, and offer text search and manual entry. |
| Map fails to load | Keep recording and showing numbers, and show a map-unavailable indicator. |
| Stage energy exhausted | Show the exhausted message, offer to end the Stage, and link to workouts and runs. |
| Stage completion revoked on sync | Mark the Stage REVOKED, show which Stage and why, and relock later Stages that depended on it. |
| Health Connect unavailable or not granted | Hide the Health Connect rows and keep all other features. |

## Testing Strategy

### Approach

Property-based testing applies to this project because most of the logic lives in pure functions and deterministic state machines: stat conversion, combat and Stage simulation, rating, pairing, bracket, validators, scaling, form verification, run plausibility, daily bonuses, rotation, Streak and history aggregation. It does not apply to camera capture, pose-model accuracy, rendering output, GPS hardware, third-party APIs, infrastructure wiring or timing budgets. Those use the example, integration and device tests below.

All tests follow the real-implementations-only steering rule. No mocking libraries, fakes, stubs or in-memory stand-ins are used. Pure logic takes time and randomness as explicit parameters, so property tests pass generated timestamps and seeds directly instead of replacing a clock. Integration tests run against real hosted services.

### Property-based tests

- **Library:** Kotest Property (`io.kotest:kotest-property`) on the JVM for `core`, `server` decision functions and the client's pure logic. Each property test is a plain JVM test, so it runs without a device.
- Do not write a custom property-testing framework.
- Each of Properties 1 to 63 is implemented by exactly one property-based test.
- Each test runs at least 100 iterations (`PropTestConfig(iterations = 100)` or higher).
- Each test carries a comment tag in this format: `Feature: kingmoth, Property {number}: {property_text}`.
- **Generators** (`Arb`):
  - Rep counts and records, with unverified, duplicate and out-of-window variants
  - conversion tables, including missing, negative and cap-fraction-of-1 values
  - joint-angle trajectories with timestamps for every Supported_Exercise
  - action sequences, health pairs and rating pairs
  - queues and tournament player sets
  - usernames, including unicode and boundary lengths
  - screen sizes
  - location fix sequences, with mock flags, speed spikes and gaps
  - hydration and food entries with edits and deletions
  - dates and time zones, Campaign progress and Stage seeds
- Combat and Stage tests drive `CombatEngine.step` and `StageEngine.step` directly with seeded action sequences, and also check determinism by running the same inputs twice.

### Unit and example tests

- Camera permission denied path and settings action (Req 1.1, 1.4).
- Caterpillar_Model load failure keeps counting and shows the indicator (Req 1.11), using a real `.glb` path that does not exist in the APK.
- Rep sound and indicator started on `RepCounted`, rep count formatting at 0 and 9,999 (Req 2.8, 2.9).
- Hatching: skip control visible, 3 to 5 s asset duration, failure fallback, Stage hatching (Req 5.1 to 5.7).
- Initial arena layout, attack start within one tick (Req 6.1, 6.4).
- HUD timer, round counter, arena background choice, Campaign_Style HUD and keypad mapping (Req 8.4, 8.5, 8.9, 8.10).
- Missing asset blocks Match and Stage start with a named error (Req 8.8).
- Ranked no-opponent prompt repeated after 60 s (Req 10.7, 10.9).
- Sign-in, dashboard and history failure states show an error and no numbers (Req 12.5, 14.9, 16.6).
- Fitness_Dashboard is the start destination, and every fitness screen opens without the Games_Section (Req 14.1, 14.4, 14.5).
- Schema test that no `protocol` DTO has a keypoint or image field, and that run, stats and bonus DTOs have no client-writable derived fields (Req 12.7, 13.10).
- Config loader rejects each config file with one field removed, naming the field.

### Integration tests (real hosted services)

- **Server against the hosted Cloud SQL test instance:**
  - ledger ingestion, deduplication for all record types and the leaderboard update within 10 s
  - account deletion removing activity records and revoking tokens within 60 s, and sign-in load within 5 s
  - Tournament lifecycle tests create Tournaments whose Logging_Window starts and ends a few seconds after creation, so the real server clock drives the lock and bracket steps (Req 3.4, 9, 10.5, 12.4, 12.6, 13.11).
- **Two real WebSocket clients against the deployed `MatchHost` on the dev Cloud Run service:**
  - p95 snapshot latency under 200 ms over 1,000 inputs
  - disconnect and reconnect
  - authoritative state (Req 13.1 to 13.3)
- Duel flow with two clients: invitation, synchronized start within 1 s, opponent Rep display within 5 s (Req 11.3, 11.5, 11.12).
- **Nutrition:** real calls to the Open Food Facts API for known barcodes and an unknown barcode, real calls through the deployed Nutrition_Proxy to Gemini for text search. Food_Photo tests are skipped by user decision (Req 19.1 to 19.4, 19.12 to 19.15). These tests run in CI with the Gemini key from Secret Manager.
- **Run ingestion:** recorded real GPS runs (fix logs and step counts captured on the Pixel 6a, stored in Git LFS) are posted to the server, which must reproduce the client's plausibility verdict (Req 13.9, 17).
- **Campaign sync:** Stage results recorded on a device are posted, and the server replay must match. A result whose records are then rejected must be revoked (Req 20.12, 20.13).

### Device tests (Pixel 6a reference device)

- **Pose benchmark:** extraction at or above 15 fps over any 1 s window, with the SceneView_Overlay running, overlay latency under 200 ms, and camera release within 1 s (Req 1.2, 1.3, 1.6, 1.12).
- **Frame time:** 10 minutes of a Match and a Stage driven by a recorded input sequence, at an average of 30 fps or more with no frame over 100 ms (Req 8.7), using Macrobenchmark `FrameTimingMetric`.
- **Assets:** a check that every Arena, strip, effect and portrait has the HD size and cell layout the renderer expects (Req 8.1).
- Screenshot tests for both HUD styles and fullscreen cover scaling at several screen sizes (Req 8.2, 8.6, 8.9).
- **Pose accuracy:** recorded labeled clips of each of the ten Supported_Exercises, with good and bad form, run through the real MediaPipe model and `FormVerifier` as a regression suite (Req 2). Anti-cheat source checks use recorded clips of screens, still images and looped video.
- **Run tracking:** a real outdoor run on the device with the screen off checks background recording and the notification (Req 17.4). A mock-location app on a test device checks mock detection (Req 17.7).
- **Health Connect:** a device with Health Connect and real step and hydration data checks the import and labeling (Req 17.13, 18.10).

### Open items

- **API keys:** the user supplies the Gemini and Maps keys and the hosted dev and test environment credentials before integration tests run. Code reads them from Secret Manager (server) or build-time environment (Maps), so no key is in the repository.
- **Real art assets** must exist before the matching features can ship. No placeholders are allowed:
  - Versus_Style Fighter sprites, portraits and the mountain and temple Arenas
  - Campaign_Style HUD frame, emblem, Stage backgrounds and enemy sprites
  - the hatching animation
  - the 3D `caterpillar.glb` with `Idle`, `Grow` and `Rejuvenate` animations
- **Balance values:** every default in this document (conversion, combat, activity, nutrition, Stage unlock and enemy values) is a starting point to tune in play tests.
- **Anti-cheat limits:** source-liveness heuristics and run plausibility are best effort. Server checks and review of flagged records are part of the same defense.
- **SceneView toolchain:** compileSdk 37, AGP 9.4+, Kotlin 2.3+ and JVM 21 are required by SceneView 4.69.5. Every other library must be checked for compatibility with that toolchain when versions are pinned.
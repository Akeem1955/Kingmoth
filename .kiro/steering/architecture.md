# Architectural Rules

## Modules
- `core`: pure Kotlin, no Android or Ktor imports. Contains Stat_Converter, Combat_Engine (Match and Stage), enemy AI, rating formula, run plausibility, daily pool and bonus evaluation, challenge rotation, Stage unlock, Streak, history aggregation, and balance config loading and validation.
- `protocol`: serializable DTOs shared by client and server.
- `app`: Android entry point, Hilt setup and navigation.
- `data`: network clients, Room outbox, Health Connect reader, local storage and repositories.
- `pixel-ui`: shared rendering library (PixelRenderer, both HUD styles, touch overlays, hatching, asset loading). It holds no screens or navigation.
- Feature modules, one per feature area: `feature-fitness` (dashboard, goals, history), `feature-workout` (AR_Workout_View, pose, SceneView overlay, library, plans, Daily_Challenge), `feature-activity` (runs, hydration, reminders), `feature-nutrition` (barcode, search, Food_Log), `feature-modes` (Modes 1 to 3), `feature-campaign` (Mode 4), `feature-account`.
- `server`: Ktor application. Depends on `core` and `protocol`.
- Dependencies point inward. Feature modules depend only on `core`, `data`, `protocol` and `pixel-ui`. Feature modules do not depend on each other. `core` depends on nothing in the project.

## Fitness-first navigation
- The app opens on the Fitness_Dashboard. The game modes live in the Games_Section.
- Every fitness feature (workouts, runs, water, food, history) works without entering the Games_Section. No fitness module depends on a game module.

## Client pattern
- MVVM with unidirectional data flow. Each screen has a ViewModel that exposes one immutable UI state and accepts events. UI renders state and sends events. UI never holds business logic.
- Repositories are the only layer that touches network or storage.
- Hilt provides all dependencies. No manual singletons or service locators.

## Server authority
- The server hosts the authoritative Combat_Engine state for online matches (Modes 1 to 3). Clients send inputs and render returned state.
- The server derives Fighter_Stats, Energy_Pool, Stamina and every daily bonus from the Workout_Ledger. It rejects any client-submitted stats, bonuses, run distance or run status, and re-runs run plausibility itself.
- The Workout_Ledger accepts each Rep record, Run_Record, Hydration_Entry and Food_Log entry once per unique record identifier.
- Mode 4 (Campaign) runs on the client with the shared Combat_Engine and a seeded RNG, but its stats still come from ledger records. The server re-derives the pool, replays each synced Stage from its seed and input log, and revokes completions that relied on rejected records.

## Mode pool isolation
- Modes 1 and 3 use Camera_Verified Reps only. Self_Reported data (water, food, Health Connect), runs, Stamina and bonuses never feed them. Enforce this in the types: their pool inputs have no fields for that data.
- Modes 2 and 4 use all verified activity plus bonuses. Self_Reported effects are capped below verified activity by the conversion table.

## Determinism
- Stat_Converter, Combat_Engine and every rule in `core` are pure and deterministic. No wall-clock reads, random calls or I/O inside them. Time, time zone and random seeds enter as explicit parameters.

## Configuration, not hardcoding
- Game balance and content values live in versioned config files in the `core` module. This covers:
  - the conversion table and the combat table, including energy costs, damage and block reduction
  - Form_Rules (joint-angle thresholds, minimum cycle durations, hold intervals)
  - timeouts and rating constants
  - activity limits (run speed, step ratio, hydration ranges) and nutrition tolerances
  - goal ranges, Workout_Plans, Daily_Challenge rotation and Run_Challenges
  - Stages, Enemy_Waves and enemy definitions
- Config files are loaded and validated at startup. If a file is missing or invalid, startup fails with a clear error. No fallback defaults in code.
- Environment values (URLs, project IDs, database addresses) come from environment configuration. Secrets come from Google Secret Manager. Never put them in code, config files in the repo, or logs.

## Privacy
- Workout camera frames and body keypoints stay on the device. Only Rep records, Run_Records, Hydration_Entries, Food_Log entries, Stage results and keypoint-free summaries go to the server.
- A Food_Photo leaves the device only when the player submits it. The server uses it for that one request and never stores or logs it.
- Location data is stored only as the route inside a Run_Record. Deleting the run deletes the route. Account deletion removes all activity records. Never log coordinates.
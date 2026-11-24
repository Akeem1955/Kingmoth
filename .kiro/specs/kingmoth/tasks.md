# Implementation Plan

Tasks build inward-out: the pure `core` module first (fully testable on the JVM), then `protocol`, the server, the `data` layer, the shared `pixel-ui` library, and the feature modules. Tasks that need a dependency that is not ready yet (API keys, hosted environments, art assets, recorded clips) stop at that point and ask the user, per the real-implementations-only steering rule.

- [x] 1. Set up the repository and build
  - Initialize Git, `.gitignore` (build output, `local.properties`, `secrets.properties`), and `.gitattributes` with Git LFS patterns for recorded clips, GPS logs, meal photos, sprites and `.glb` models
  - Gradle wrapper 9.9.2, `settings.gradle.kts` with every module from the design module table, version catalog `gradle/libs.versions.toml`
  - Toolchain: Kotlin 2.4.21, JVM toolchain 21 (Foojay resolver), AGP 9.5.1, compileSdk 37, minSdk 26, targetSdk 35
  - ktlint and detekt wired into every module so `check` fails on any violation
  - GitHub Actions workflow running `check` on push and pull request
  - _Requirements: steering tech-stack, coding-style_

- [x] 2. Implement config loading and validation in `core`
  - [x] 2.1 Config schemas and `ConfigLoader`
    - kotlinx.serialization models for `form-rules.json`, `conversion.json`, `combat.json`, `activity.json`, `nutrition.json`, `goals.json`, `workout-plans.json`, `challenges.json`, `run-challenges.json`, `campaign.json`, `enemies.json`, `controls.json`, `timeouts.json`, `rating.json`
    - Each file is validated on load; a missing file or invalid field returns a sealed error naming the file and field. No defaults in code.
    - _Requirements: 4.9, 4.11, 15.9_
  - [x] 2.2 Write the config files with the default values from the design
    - _Requirements: 2.11 to 2.20, 3.2, 4.3, 17.6, 17.8, 18.1, 18.3, 20.2_
  - [x] 2.3 Write property test for complete exercise rules
    - **Property 44: Every Supported_Exercise has complete rules**
    - **Validates: Requirements 2.1, 4.3, 15.1, 15.9**

- [x] 3. Implement the Stat_Converter in `core`
  - [x] 3.1 `PoolInput` sealed type, `StatConverter.derive`, `caterpillarScale`, `verifiedOnly`, match and Stage entry check
    - _Requirements: 4.1 to 4.11, 9.13, 10.1, 10.10, 11.14, 17.10, 17.11, 20.3_
  - [x] 3.2 Write property tests for stat derivation
    - **Property 1: Stat derivation formula** — **Validates: Requirements 4.1, 4.2, 4.3, 4.4, 4.6**
    - **Property 2: Order and time independence** — **Validates: Requirements 4.5**
    - **Property 3: Invalid conversion table is rejected** — **Validates: Requirements 4.9, 4.11**
    - **Property 4: Caterpillar size is monotone and bounded** — **Validates: Requirements 4.7**
    - **Property 5: Zero-health fighter cannot enter** — **Validates: Requirements 4.8**
    - **Property 45: Mode pool isolation** — **Validates: Requirements 9.13, 11.14, 18.9, 19.11**
    - **Property 46: Self_Reported effects are capped** — **Validates: Requirements 4.10, 4.11**
    - **Property 47: Stamina and energy cap** — **Validates: Requirements 10.10, 17.10, 17.11, 20.3**
  - [x] 3.3 Rep pool scoping and window filtering
    - _Requirements: 9.4, 9.5, 10.1, 11.6, 11.8, 11.13_
  - [x] 3.4 Write property test for scope and window filtering
    - **Property 6: Scope and window filtering of Rep pools** — **Validates: Requirements 9.4, 9.5, 10.1, 11.6, 11.8, 11.13**

- [x] 4. Implement form verification in `core`
  - [x] 4.1 Joint-angle geometry over MediaPipe landmark indices, the generic cycle phase machine, hold accrual, body-lost and reposition timing, closest-person selection, invalid-source Rep rejection, camera-switch state preservation
    - _Requirements: 1.5, 1.7, 1.8, 2.1 to 2.20, 3.1 to 3.3_
  - [x] 4.2 `CaterpillarAnchor` screen-point calculation
    - _Requirements: 1.9_
  - [x] 4.3 Write property tests for form verification
    - **Property 7: Hold model** — **Validates: Requirements 2.4, 2.5, 2.6, 2.7, 2.19, 2.20**
    - **Property 8: Movement cycle counting** — **Validates: Requirements 2.2, 2.3, 2.11 to 2.18, 3.2**
    - **Property 9: Interruptions preserve counters** — **Validates: Requirements 1.7, 2.10**
    - **Property 10: Reposition prompt** — **Validates: Requirements 1.5**
    - **Property 11: Invalid camera source discards later Reps only** — **Validates: Requirements 3.1**
    - **Property 12: Closest person is tracked** — **Validates: Requirements 3.3**
    - **Property 13: Exercise selection resets counters** — **Validates: Requirements 2.1**
    - **Property 42: Caterpillar anchor** — **Validates: Requirements 1.9**
    - **Property 43: Camera switch preserves counters** — **Validates: Requirements 1.8**

- [x] 5. Implement the Match Combat_Engine in `core`
  - [x] 5.1 `CombatEngine.newMatch` and `step`: energy gating, movement and bounds, attack resolution, blocking, rounds, sudden death, match end; input mapping for d-pad, keypad and keyboard
    - _Requirements: 6.1 to 6.12, 7.1 to 7.7_
  - [x] 5.2 Write property tests for combat
    - **Property 17: Movement stays inside the Arena** — **Validates: Requirements 6.2, 6.3**
    - **Property 18: Damage formula** — **Validates: Requirements 6.5, 6.6**
    - **Property 19: Round outcome** — **Validates: Requirements 6.7, 6.9, 6.10, 6.11**
    - **Property 20: Match ends at rounds-to-win** — **Validates: Requirements 6.8**
    - **Property 21: Input method equivalence** — **Validates: Requirements 6.12**
    - **Property 22: Energy accounting** — **Validates: Requirements 7.1, 7.3, 7.4, 7.7**
    - **Property 23: Energy bounds and result** — **Validates: Requirements 7.2, 7.6**

- [x] 6. Implement the Stage engine and Campaign rules in `core`
  - [x] 6.1 `SplitMix64`, `EnemyAi`, `StageEngine` (scrolling, waves, scroll lock, pause, end states), `StageUnlock`, daily energy accounting, sync verdict function
    - _Requirements: 6.13 to 6.15, 20.1 to 20.14_
  - [x] 6.2 Write property tests for the Campaign
    - **Property 57: Stage unlock** — **Validates: Requirements 20.1, 20.2**
    - **Property 58: Stage determinism** — **Validates: Requirements 6.15, 20.12**
    - **Property 59: Stage energy and waves** — **Validates: Requirements 6.13, 6.14, 20.5, 20.6**
    - **Property 60: Stage outcomes and daily energy** — **Validates: Requirements 20.4, 20.7, 20.8, 20.9, 20.10**
    - **Property 61: Campaign sync revocation** — **Validates: Requirements 20.12, 20.13**

- [x] 7. Implement mode, account and display rules in `core`
  - [x] 7.1 `RatingFormula`, `Pairing`, `BracketBuilder` and bracket progression, no-show resolution, tournament window validation, `SprintTimerValidator`, duel invitation and outcome rules, `UsernameValidator`, disconnect window, `PixelScaler`, Versus_Style HUD layout and bar fill, hatching start guard
    - _Requirements: 5.6, 8.2, 8.3, 8.6, 9.1 to 9.12, 10.2 to 10.4, 10.6, 10.8, 11.1 to 11.11, 12.1 to 12.3, 13.4 to 13.8_
  - [x] 7.2 Write property tests for mode and display rules
    - **Properties 24 to 41** — **Validates: the requirements listed for each property in the design**

- [x] 8. Implement activity, nutrition and fitness rules in `core`
  - [x] 8.1 `RunPlausibility`, `StaminaConverter`, `DailyBonusEvaluator`, hydration unit conversion, `ChallengeRotation`, Daily_Challenge completion, `StreakCalculator`, `GoalValidator`, `HistoryAggregator`, `NutrientMath`
    - _Requirements: 14.6 to 14.8, 15.5 to 15.8, 16.2, 16.4, 16.5, 17.6 to 17.11, 18.1 to 18.3, 18.7, 18.8, 19.5, 19.9, 19.10_
  - [x] 8.2 Write property tests for activity, nutrition and fitness rules
    - **Properties 48 to 56** — **Validates: the requirements listed for each property in the design**

- [x] 9. Checkpoint: `core` complete
  - Run `./gradlew :core:check` and make sure every test, ktlint and detekt pass. Ask the user if questions arise.

- [x] 10. Implement the `protocol` module
  - Serializable DTOs for Rep, run, hydration, food and Stage records, stats responses, WebSocket client and server messages, with strict decoding that rejects unknown fields and no client-writable derived fields
  - Schema test that no DTO carries keypoints, images (except the Food_Photo upload body) or client-derived values
  - _Requirements: 12.7, 13.7 to 13.11_

- [ ] 11. Implement the server
  - [ ] 11.1 Ktor application, environment config, Secret Manager access, Flyway migrations for every table in the design, health check, Cloud Run container
    - Needs: the hosted dev and test Cloud SQL instances and Secret Manager entries (ask the user)
  - [x] 11.2 Accounts: registration, Argon2id hashing, JWT access and refresh tokens, revocation, profile, account deletion job
    - _Requirements: 12.1 to 12.6, 12.9_
  - [x] 11.3 Workout_Ledger ingestion for all record types with deduplication and server-side run plausibility; stats endpoint
    - _Requirements: 3.4, 3.6, 13.9 to 13.11, 17.12_
  - [x] 11.4 Nutrition_Proxy: USDA search and Gemini Food_Photo recognition with USDA nutrient lookup, rate limiting, no photo storage
    - Needs: USDA and Gemini API keys in Secret Manager (ask the user)
    - _Requirements: 12.10, 19.4, 19.12 to 19.15_
  - [ ] 11.5 Matchmaking: `MatchHost` WebSocket at 30 Hz, ranked queue, rating and Leaderboard, Tournament lifecycle, Duel manager
    - _Requirements: 9, 10, 11, 13.1 to 13.8_
  - [ ] 11.6 Campaign sync with replay verification and revocation
    - _Requirements: 20.12, 20.13_
  - [ ] 11.7 Write integration tests against the hosted test environment
    - Ledger, deduplication, leaderboard timing, tournament lifecycle, two-client WebSocket latency and reconnect, Duel flow, nutrition APIs, recorded GPS run ingestion, Campaign sync
    - Needs: recorded GPS runs and meal photos (ask the user)

- [ ] 12. Implement the `data` module
  - Room database and outbox with retry and manual resubmit, WorkManager sync, REST client with token refresh, Open Food Facts client, Health Connect reader, DataStore settings, repositories exposing `Flow`s
  - _Requirements: 3.5, 3.7, 14.3, 14.10, 17.13, 18.10, 19.1 to 19.3_

- [ ] 13. Implement the `pixel-ui` library
  - `PixelRenderer` SurfaceView loop, integer scaling, palette check task, `AssetLoader` with named failures, Versus_Style and Campaign_Style HUDs, d-pad and keypad overlays, hatching player
  - Needs: the real sprite, portrait, Arena, Stage, HUD and hatching art (ask the user)
  - _Requirements: 5, 7.5, 8_

- [ ] 14. Implement `feature-account` and the `app` shell
  - Hilt setup, navigation with the Fitness_Dashboard as start destination, bottom navigation, registration, sign-in, profile and deletion screens
  - _Requirements: 12, 14.1, 14.4, 14.5_

- [ ] 15. Implement `feature-fitness`
  - Fitness_Dashboard, goals, Streak, history list and charts, error states without default values
  - _Requirements: 14, 16_

- [ ] 16. Implement `feature-workout`
  - [ ] 16.1 AR_Workout_View: CameraX front camera and switch, MediaPipe Pose Landmarker live stream with GPU and CPU delegates, keypoint overlay, `SourceLivenessCheck`, workout HUD, sounds and haptics
    - _Requirements: 1.1 to 1.8, 2, 3.1 to 3.4_
  - [ ] 16.2 SceneView_Overlay with the Caterpillar_Model, anchoring, growth and animations, failure indicator
    - Needs: the real `caterpillar.glb` with `Idle`, `Grow` and `Rejuvenate` animations (ask the user)
    - _Requirements: 1.9 to 1.12, 4.7, 18.7_
  - [ ] 16.3 Workout library, Workout_Plans and Daily_Challenge screens
    - _Requirements: 15_
  - [ ] 16.4 Pose regression and device benchmarks
    - Needs: recorded real clips for all ten exercises and the cheating cases (ask the user)

- [ ] 17. Implement `feature-activity`
  - Run_Tracker foreground service, permissions, Maps Compose route map with map-failure handling, run history, Run_Challenges, hydration tracker and reminders, Health Connect permission flow
  - Needs: the Maps API key (ask the user)
  - _Requirements: 17, 18_

- [ ] 18. Implement `feature-nutrition`
  - ML Kit barcode scanner, Open Food Facts lookup, USDA search, Food_Photo capture and confirm screen, manual entry, Food_Log and totals
  - _Requirements: 19_

- [ ] 19. Implement `feature-modes`
  - Tournament, ranked queue and Leaderboard, Duel creation, invitation and sprint screens, `MatchClient` WebSocket rendering through `pixel-ui`
  - _Requirements: 5, 9, 10, 11, 13_

- [ ] 20. Implement `feature-campaign`
  - Stage list, `CampaignRunner` at 30 Hz, Stage summary, retry, energy exhausted prompt, offline results and sync status, revocation display
  - _Requirements: 20_

- [ ] 21. Final checkpoint
  - Run `./gradlew check` for every module, the integration tests against the hosted test environment, and the Pixel 6a device tests. Ask the user if questions arise.

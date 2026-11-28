# Tech Stack

KingMoth is a native Android fitness app and game (Kotlin) with a Ktor server. Do not introduce other languages, frameworks, platforms or libraries without asking.

## Client (Android)
- Language: Kotlin 2.3 or newer. Java and Kotlin JVM target 21.
- SDK levels: compileSdk 37 with minor API level 2 (platform 37.2, required by Compose BOM 2026.11.01), minSdk 26, targetSdk 35. Build with AGP 9.4.0 or newer (the build uses 9.5.1 on Gradle 9.9.2).
- The compileSdk, AGP, Kotlin and JVM levels are set by SceneView 4.69.5. Check every other library against them when you pin versions.
- UI: Jetpack Compose for menus, fitness screens and HUD chrome outside the fight.
- Camera: CameraX, front camera by default, with a switch to the rear camera.
- Pose estimation: MediaPipe Pose Landmarker (lite model, live-stream mode, GPU delegate with CPU fallback), run on device. Camera frames never leave the device.
- AR caterpillar: SceneView `io.github.sceneview:sceneview:4.69.5`. Use only the 3D `SceneView` composable, as a transparent overlay (`isOpaque = false`, `SurfaceType.TextureSurface`, `FrameRatePolicy.OnDemand(maxFps = 30)`) over the CameraX preview. Do not use `arsceneview` or `ARSceneView`, because ARCore would take over the camera. `llms.txt` in the repo root is the SceneView API reference. SceneView 4.18.0 is the documented fallback for an older toolchain, and it is not used.
- Combat rendering: custom SurfaceView, fixed 30 Hz simulation, HD 2D art drawn at the display's own resolution with filtered scaling (2400x1080 Arenas, 512x512 Fighter cells), for both the Versus_Style and the Campaign_Style.
- Run tracking: Fused Location Provider (`play-services-location`), the `TYPE_STEP_COUNTER` sensor, and a foreground service of type `location`.
- Health data: Health Connect (`androidx.health.connect:connect-client`), read only, steps and hydration.
- Food: ML Kit barcode scanning (bundled model), and the Open Food Facts API called from the client. The Gemini API (food search and Food_Photo recognition, including nutrient values) is called only through the server. USDA FoodData Central is not used (user decision).
- Run map: Maps Compose (Google Maps SDK). The Maps key comes from the `MAPS_API_KEY` build environment or an untracked `secrets.properties`, and is restricted to the app package and signing certificate.
- Background work: WorkManager (outbox sync, water reminders). Local storage: Room and DataStore.
- Dependency injection: Hilt.
- Reference device: Google Pixel 6a.

## Server
- Ktor. WebSocket for online matches. REST for the Workout_Ledger, activity records, accounts, the leaderboard, Campaign sync and the Nutrition_Proxy.
- The Nutrition_Proxy calls the Gemini API (`generateContent` with a JSON response schema) for food search and Food_Photos, and Gemini supplies the nutrient values. The Gemini model id is environment configuration. The key is read from Google Secret Manager and is never shipped in the APK.
- Database: PostgreSQL on Google Cloud SQL. Instance `kingmoth-db` (connection `tunjiax-wallet-482614:europe-west1:kingmoth-db`): PostgreSQL 17, Enterprise edition, `db-f1-micro`, 10 GB HDD, zonal, no automated backups (the cheapest tier, chosen by the user). Databases `kingmoth_dev` and `kingmoth_test`, user `kingmoth` with its password in `kingmoth-db-password`. No authorized networks: connect through the Cloud SQL Auth Proxy or from Cloud Run.
- Authentication: own auth in Ktor. Hashed credentials and JWT issued by the server. Username rules come from the requirements (3 to 20 characters, letters, digits, underscores, unique case-insensitively).

## Shared
- A pure-Kotlin `core` module holds the Stat_Converter, Combat_Engine (Match and Stage), run plausibility, daily pool, challenge rotation, Campaign rules and config loading. Client and server both use it so results are identical.
- A `protocol` module holds the serializable DTOs (kotlinx.serialization).

## Infrastructure
- Cloud only, on Google Cloud (server on Cloud Run, database on Cloud SQL). There is no local database or local server for development. Developers work against real hosted dev environments.
- Source hosting and CI: GitHub and GitHub Actions.
- Secrets: Google Secret Manager (database credentials, JWT signing key, Gemini API key).
- Project: `tunjiax-wallet-482614` (chosen by the user; shared with another app). Every KingMoth resource is named with a `kingmoth-` prefix and secrets carry the label `app=kingmoth`. Secret names: `kingmoth-db-password`, `kingmoth-jwt-secret`, `kingmoth-gemini-api-key`. The Gemini model id is `gemini-4-hydrogen`.
- API keys: `kingmoth-gemini` (Gemini API only) and `kingmoth-maps-android` (Maps SDK for Android only, restricted to `com.kingmoth.app` and the signing certificate; the release certificate must be added before release).

## Testing tools
- Kotest Property for property-based tests (100 or more iterations per property).
- Real PostgreSQL: the hosted test instance when `KINGMOTH_TEST_DATABASE_URL` is set, otherwise a real PostgreSQL server binary started on the developer machine for the test run (approved by the user while no hosted test instance exists). Real Ktor server (Ktor test host running the real application module), real MediaPipe model, real Open Food Facts and Gemini APIs. The Gemini photo test is skipped by user decision.
- Macrobenchmark for frame timing on the Pixel 6a.
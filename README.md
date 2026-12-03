# KingMoth 🦋⚔️

**Your sweat is the power source.** KingMoth is an Android fitness app with a 2D fighting game built in. The camera counts your clean Reps on the device, every Rep becomes your Fighter's health, attack, armor and energy, and you spend that energy in fights against a learning computer opponent, online rivals and friends.

Built with [Kiro](https://kiro.dev) for the Kiroween 2026 hackathon, Frankenstein category.

## ⬇️ Download the app

**[Download KingMoth.apk (Google Drive)](https://drive.google.com/file/d/1OnYxISOK0wHD6rjk_UJbbkXd_CV7Nzfy/view?usp=sharing)**, about 236 MB.

To install it on an Android phone (Android 8.0 or newer):
1. Open the link on the phone and download the file.
2. Tap the downloaded file. If Android asks, allow your browser or file manager to install unknown apps.
3. Open KingMoth, finish the short setup (choose your Fighter, set your daily goals), then create an account.
4. Do a few squats in **Workout** to build health, then go to **Games** and fight.

The APK is a debug build that already points at the live KingMoth server, so online ranked matches and friend codes work straight away.

## What it does

**Fitness first**
- Camera-verified workouts for ten exercises, including push-ups, squats, lunges, planks and burpees. Only clean Reps count.
- Pose tracking runs on the phone. Camera frames never leave the device.
- A daily dashboard with goals for Reps and water. The app opens on fitness, not on the game.

**Your workouts power the game**
- Leg exercises build health, push-ups and burpees build attack, planks and wall sits build armor, and every Rep adds energy.
- Every punch, kick and special spends energy. The pool is split across the rounds, so you can't refill it in the middle of a Match.
- An AR caterpillar grows on your camera feed as you earn energy.

**A real fighting game**
- Four moth Fighters, each with a signature special, including long-range projectiles you can jump over.
- Dashes, diagonal jumps over the opponent, crouch-walking and blocking.
- Practice against a computer opponent that learns your habits during the Match and plans ahead with the real game engine.
- Online ranked Matches with ratings, and friend Matches through a 6-character code you share from the app.
- The Fighter you choose sets the colors and mascot of the whole app.
- Music for menus, fights and workouts, and sound effects for every hit, block and KO.

## How it works

| Part | Technology |
|---|---|
| App | Kotlin, Jetpack Compose, Hilt, Room, DataStore |
| Pose tracking | MediaPipe Pose Landmarker with CameraX, on device |
| AR | SceneView with a 3D caterpillar model over the camera feed |
| Fight engine | A pure, deterministic Kotlin `core` module at a fixed 30 ticks per second, shared by the app and the server |
| Computer opponent | An n-gram habit model plus a lookahead search with the real engine, with varied reaction times and deliberate mistakes |
| Server | Ktor with WebSockets on Google Cloud Run |
| Data | PostgreSQL on Cloud SQL through a Cloud SQL Auth Proxy sidecar, secrets in Secret Manager |
| Tests | Kotest property-based tests with at least 100 iterations each |

The server is the authority for online play. It derives every Fighter's stats from that player's workout records, runs the fight itself, and accepts only inputs from the clients, so stats can't be faked.

All game balance lives in validated JSON files in `core/src/main/resources/config/`: damage, energy costs, block reduction, the computer opponent's behavior and goal ranges. The app and the server refuse to start if any file is invalid.

## Repository layout

| Module | Contents |
|---|---|
| `core` | Fight engine, Stat_Converter, computer opponent, game rules and config loading. No Android code. |
| `protocol` | The messages shared by the app and the server |
| `server` | Ktor server: accounts, workout ledger, ranked and friend Matches, Nutrition_Proxy |
| `data` | Network clients, local storage and repositories |
| `pixel-ui` | Fight renderer, touch controls, themes, audio and the game art and sound |
| `feature-account` | First-run setup, sign-in and account creation |
| `feature-fitness` | The daily dashboard |
| `feature-workout` | Camera workouts and the AR caterpillar |
| `feature-modes` | Games: Fighter selection, Practice, Online and friend Matches |
| `app` | The Android app entry point and navigation |
| `deploy` | The Cloud Run service definition |

## How we used Kiro

Everything Kiro produced is in the [`.kiro`](.kiro) folder.

- **Specs.** The product spec in `.kiro/specs/kingmoth/` has 20 requirements, a design with 63 correctness properties, and a 50-task plan. The bugfix spec in `.kiro/specs/fight-energy-actions-fix/` fixed round-2 energy and added the dash, with tests written to fail on the broken code before the fix.
- **Steering.** Four docs in `.kiro/steering/` set the architecture, tech stack, coding style and a rule that bans mocks, fakes and placeholder art.
- **Property-based testing.** 90 Kotest property checks across 15 test files test the spec's correctness properties.
- **Agents.** Kiro's bugfix, context-gathering and task sub-agents split the larger jobs and ran them in parallel.
- **Vibe coding with simulations.** Feedback from playing on a phone became headless engine simulations that measured each problem before Kiro fixed it.

## Build from source

You need JDK 21 and the Android SDK with platform 37.2.

1. Create `secrets.properties` in the repo root. It is gitignored.
   ```
   KINGMOTH_API_URL=https://your-server-url
   MAPS_API_KEY=your-maps-key
   ```
   Without `KINGMOTH_API_URL` the app runs in local mode, with online play hidden.
2. Build and install the app on a connected phone:
   ```
   ./gradlew :app:installDebug
   ```
3. Run the tests:
   ```
   ./gradlew check
   ```

To deploy the server, follow the steps at the top of [`deploy/kingmoth-server.yaml`](deploy/kingmoth-server.yaml).

## Credits

The Fighter art, app icon, sound effects and music were generated for this project from the prompts in [`docs/`](docs). Their sources are listed in [`docs/kingmoth-sound-sources.md`](docs/kingmoth-sound-sources.md).

## License

[MIT](LICENSE)

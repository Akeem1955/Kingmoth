# Real Implementations Only

There is zero room for mock, fake or placeholder code in this project.

## Forbidden
- Mocking libraries (Mockito, MockK and similar), fake or stub classes, in-memory stand-ins for the database, network, camera, GPS or third-party APIs, and fake test servers.
- Hardcoded sample data, magic numbers for game balance, dummy accounts, fake leaderboard entries, sample foods, canned API responses.
- Placeholder art, placeholder 3D models, placeholder strings, `TODO()` bodies, empty implementations, or "temporary" fallback values.
- Silent fallbacks that hide a missing dependency.

## Required
- Tests run against real services: the hosted PostgreSQL test instance, the real Ktor server, the real MediaPipe model, the real Open Food Facts API, and USDA FoodData Central and the Gemini API through the real Nutrition_Proxy.
- Food_Photo tests use real photos of real meals stored in Git LFS.
- Pose tests replay real recorded workout videos stored in the repo (Git LFS) through the real pose model. Record real clips of good form and bad form for all ten Supported_Exercises: pushup, squat, plank, lunge, jumping jack, situp, burpee, mountain climber, high knees and wall sit. Also record cheating cases (screen, still image or looped video as the camera source).
- Run tests replay real recorded GPS runs (location fix logs and step counts captured on a real device, stored in Git LFS), including a real mock-location case.
- Pure logic takes time and seeds as parameters, so tests pass real values directly instead of faking a clock or RNG.
- Real device checks on a physical Pixel before release.
- Balance values come from the validated config files described in the architecture rules.
- Art must be real, finished assets:
  - Versus_Style Fighters, portraits and Arenas
  - Campaign_Style HUD, emblem, Stages and enemies
  - the hatching animation
  - the 3D caterpillar `.glb` with its animations

## When a real dependency is not ready
Stop and ask the user. Do not add placeholders, stubs, fake data or TODO implementations. Report the blocker, leave the unfinished piece out of the change, and wait for direction. This applies to missing art and 3D models, missing API keys, and dependencies listed as pending confirmation in the tech stack.
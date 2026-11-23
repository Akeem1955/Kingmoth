# Coding Style

- Follow the official Kotlin coding conventions.
- ktlint enforces formatting. detekt enforces static analysis. Both run in GitHub Actions and the build fails on any violation. Do not disable rules or add suppressions without asking.
- Names describe what a thing is. Use the glossary terms from the requirements (Workout_Tracker, Fighter, Energy_Pool, Rep, Run_Record, Hydration_Entry, Food_Log, Stage, Enemy_Wave) as class and type names in PascalCase.
- Prefer immutable data: `val`, data classes, immutable collections.
- Use sealed types for states, events and results. Handle every case. No catch-all `else` that hides new cases.
- Use `Result` or sealed error types for expected failures. Throw exceptions only for programmer errors and invalid startup configuration. Never swallow exceptions.
- No `!!`. No unchecked casts. No `TODO()`, no empty function bodies, no commented-out code.
- Coroutines: structured concurrency only. Inject dispatchers. No `GlobalScope`.
- Keep functions small and single-purpose. Validate input at trust boundaries (network, camera, user input, config files).
- Comments explain why, not what. Public APIs in `core` have KDoc.
- One concern per commit. Commit messages describe the change in the imperative mood.
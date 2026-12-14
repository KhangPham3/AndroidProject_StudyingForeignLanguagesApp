---
name: android-build
description: >-
  Verify Android Jetpack Compose client compilation with Gradle assembleDebug and unit tests.
  Use after any edit inside android-client/.
---

# Build Android Client

1. Ensure `android-client/local.properties` points `sdk.dir` to the local Android SDK (never commit `local.properties`).
2. Run from `android-client/`:
   ```bash
   ./gradlew assembleDebug
   ```
3. Optionally run JVM unit tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```

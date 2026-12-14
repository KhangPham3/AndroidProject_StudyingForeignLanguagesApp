# Android Clean Architecture Rules

1. **Tech Stack:** Kotlin, Jetpack Compose (Material 3), MVVM + Clean Architecture, Coroutines & StateFlow, Room (SQLite), Retrofit2, OkHttp (WebSocket), `AudioRecord`, WorkManager, FCM. Minimum SDK 26. No XML layouts, no Flutter/React Native.
2. **Layer Isolation:** Never call Retrofit or Room directly inside `@Composable` functions. All UI state must flow through a `ViewModel` via `StateFlow`.
3. **Threading:** All network requests, Room DB writes, and `AudioRecord` PCM capture must run on `Dispatchers.IO`.
4. **Offline-First Sync:** Persist `user_memory_states`, `review_logs`, and draft `submissions` locally with `isSynced: Boolean`. `SyncWorker` syncs unsynced records idempotently via `POST /api/v1/sync/batch`.
5. **Verification:** Run `./gradlew assembleDebug` inside `android-client/` after modifying Android code.

# AGENTS.md — `apps/android`

- Target: Kotlin, **API 33+ (Android 13+)**, Jetpack Compose, Room, Kotlin Coroutines, Retrofit, MediaStore, ContentObserver, Storage Access Framework (SAF), WorkManager, Android Keystore.
- `domain` MUST NOT depend on Compose, Android UI, Room, MediaStore, or WorkManager.
- Background execution via WorkManager is **approximate** — never promise exact-second cleanup or global screenshot interception.
- Do not request unrestricted storage permissions (`MANAGE_EXTERNAL_STORAGE`).
- Do not implement real media deletion or automatic platform approval before the foundation gate and applicable product phase are authorized. Unimplemented destructive adapters must fail closed.
- Private Ed25519 keys and refresh tokens belong ONLY in Android Keystore-backed encrypted storage.

# Firebase emulators (debug builds only)

- Start: `cd firebase && npx -y firebase-tools emulators:start --only auth,database --project anime-seven-sync`
- Install: `./gradlew :app:installDebug -PfirebaseEmulator=10.0.2.2` (10.0.2.2 = host machine from the Android emulator)
- Sign in with the "ล็อกอินทดสอบ (emulator)" button in the connect sheet (fake Google token, uid emu-user-1)
- Emulator UI: http://localhost:4000
- Never test against the real database.

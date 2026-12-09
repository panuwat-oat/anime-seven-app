package local.animeseven.sync.firebase

import local.animeseven.BuildConfig

/** Every Firebase URL is built here so a debug build can point at the local Emulator Suite (emulator host empty = real Firebase). */
object FirebaseUrls {
    const val EMULATOR_NS = "anime-seven-sync-default-rtdb"

    fun dbBase(databaseURL: String, emu: String = BuildConfig.FIREBASE_EMULATOR_HOST) =
        if (emu.isEmpty()) databaseURL.trimEnd('/') else "http://$emu:9000"

    /** [base] comes from [dbBase]; the emulator needs the namespace in the query. */
    fun rtdb(base: String, path: String, token: String, emu: String = BuildConfig.FIREBASE_EMULATOR_HOST) =
        "$base/$path.json?" + (if (emu.isEmpty()) "" else "ns=$EMULATOR_NS&") + "auth=$token"

    fun identity(action: String, apiKey: String, emu: String = BuildConfig.FIREBASE_EMULATOR_HOST) =
        (if (emu.isEmpty()) "https://identitytoolkit.googleapis.com" else "http://$emu:9099/identitytoolkit.googleapis.com") + "/v1/$action?key=$apiKey"

    fun secureToken(apiKey: String, emu: String = BuildConfig.FIREBASE_EMULATOR_HOST) =
        (if (emu.isEmpty()) "https://securetoken.googleapis.com" else "http://$emu:9099/securetoken.googleapis.com") + "/v1/token?key=$apiKey"
}

package local.animeseven.sync.firebase

import local.animeseven.BuildConfig

data class FirebaseConfig(
    val projectId: String,
    val apiKey: String,
    val databaseURL: String,
    val webClientId: String,
    val tvClientId: String,
    val tvClientSecret: String,
) {
    val hasTvSecret: Boolean get() = tvClientSecret.isNotEmpty()

    companion object {
        fun fromBuildConfig() = FirebaseConfig(
            BuildConfig.FIREBASE_PROJECT_ID, BuildConfig.FIREBASE_API_KEY, BuildConfig.FIREBASE_DATABASE_URL,
            BuildConfig.GOOGLE_WEB_CLIENT_ID, BuildConfig.GOOGLE_TV_CLIENT_ID, BuildConfig.GOOGLE_TV_CLIENT_SECRET,
        )
    }
}

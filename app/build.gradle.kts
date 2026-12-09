plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val appVersion: String = (project.findProperty("appVersion") as String?) ?: "1.0.0"
val appVersionCode: Int = appVersion.split(".").map { it.toIntOrNull() ?: 0 }.let { p ->
    p.getOrElse(0) { 0 } * 10000 + p.getOrElse(1) { 0 } * 100 + p.getOrElse(2) { 0 }
}
val releaseRepo = "panuwat-oat/anime-seven-app"

// Public Firebase values come from the repo; extra keys in config.json are ignored. The TV secret never lives in the repo.
@Suppress("UNCHECKED_CAST")
val fbConfig = groovy.json.JsonSlurper().parse(rootProject.file("firebase/config.json")) as Map<String, Any?>
fun fbValue(key: String): String = (fbConfig[key] as? String).orEmpty().replace("\\", "\\\\").replace("\"", "\\\"")
val tvClientSecret: String = ((project.findProperty("GOOGLE_TV_CLIENT_SECRET") as String?) ?: System.getenv("GOOGLE_TV_CLIENT_SECRET") ?: "")

android {
    namespace = "local.animeseven"
    compileSdk = 36

    defaultConfig {
        applicationId = "local.animeseven"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        buildConfigField("String", "UPDATE_REPO", "\"$releaseRepo\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${fbValue("projectId")}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${fbValue("apiKey")}\"")
        buildConfigField("String", "FIREBASE_DATABASE_URL", "\"${fbValue("databaseURL")}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${fbValue("webClientId")}\"")
        buildConfigField("String", "GOOGLE_TV_CLIENT_ID", "\"${fbValue("tvClientId")}\"")
        buildConfigField("String", "GOOGLE_TV_CLIENT_SECRET", "\"${tvClientSecret.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
    }

    signingConfigs {
        val storeFile = project.findProperty("ANIME_SEVEN_STORE_FILE") as String?
        val storePassword = project.findProperty("ANIME_SEVEN_STORE_PASSWORD") as String?
        val keyAlias = project.findProperty("ANIME_SEVEN_KEY_ALIAS") as String?
        val keyPassword = project.findProperty("ANIME_SEVEN_KEY_PASSWORD") as String?
        if (storeFile != null && storePassword != null && keyAlias != null && keyPassword != null) {
            create("release") {
                this.storeFile = file(storeFile)
                this.storePassword = storePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }
    buildTypes {
        debug {
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"${project.findProperty("firebaseEmulator") ?: ""}\"")
        }
        release {
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"\"")
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Gradle 8.14 resolution bug: constraint on kotlin-stdlib-jdk7:1.8.0 from work-runtime's transitive deps; the jdk7/jdk8 artifacts are empty shims since Kotlin 1.8.
configurations.configureEach {
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk7")
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.window)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.googleid)
    implementation(libs.qrcodegen)

    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit)
}

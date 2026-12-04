plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}
android {
    namespace = "org.sentencelab.storage"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
room { schemaDirectory("$projectDir/schemas") }
dependencies {
    api(project(":domain"))
    api(libs.room.runtime)
    api(libs.datastore)
    ksp(libs.room.compiler)
}

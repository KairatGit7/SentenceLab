plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}
java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
tasks.withType<JavaCompile>().configureEach { options.release.set(17) }
dependencies {
    api(libs.serialization)
    testImplementation(libs.junit)
}
tasks.test { inputs.dir(rootProject.file("storage/src/main/assets")) }

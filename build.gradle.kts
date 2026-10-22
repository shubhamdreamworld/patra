// AGP 9 compiles Kotlin itself ("built-in Kotlin"); the Kotlin plugin is listed only to pin
// Kotlin 2.4.20 on the build classpath (same toolchain as Dhaal).
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

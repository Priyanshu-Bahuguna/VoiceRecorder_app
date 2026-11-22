plugins {
    alias(libs.plugins.android.application) apply false
    id("org.jetbrains.kotlin.android") version "2.3.0" apply false // Re-added
    id("com.google.devtools.ksp") version "2.3.0" apply false
}
plugins {
    // AGP 9.x works with Gradle 9.6+ (we build with Gradle 9.8.2).
    // AGP 9 compiles Kotlin sources via its built-in Kotlin support;
    // the standalone org.jetbrains.kotlin.android plugin is NOT compatible
    // with the AGP 9 DSL.
    id("com.android.application") version "9.5.0" apply false
}

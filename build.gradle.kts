plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 has Kotlin built in; declaring KGP here pins a newer Kotlin than AGP's default.
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
}

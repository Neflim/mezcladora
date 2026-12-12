buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // AGP trae Kotlin incorporado; con esto se usa esta versión.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}

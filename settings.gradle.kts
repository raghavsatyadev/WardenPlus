@file:Suppress("UnstableApiUsage")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
  repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    // AppKit: a local `publishToMavenLocal` build wins, JitPack serves the tagged release.
    mavenLocal { content { includeGroup("com.github.raghavsatyadev.AppKit") } }
    google()
    mavenCentral()
    maven("https://jitpack.io") { content { includeGroup("com.github.raghavsatyadev.AppKit") } }
  }
  versionCatalogs { create("appkit") { from("com.github.raghavsatyadev.AppKit:catalog:0.2.21") } }
}

rootProject.name = "WardenPlus"

include(":composeApp", ":androidCMP", ":baselineprofile")

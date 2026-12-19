//
// Settings for the CraftEngineConverter multi-module build.
//
// Replaces the <modules> and <pluginManagement> sections of the old root pom.xml.
//
// Dependency repositories are NOT declared here: they live in the
// `craftengineconverter.java-conventions` convention plugin, the single declaration site for the
// whole build.
//

pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://repo.papermc.io/repository/maven-public/") {
            name = "papermc"
        }
    }

    // Convention plugins live in their own included build instead of buildSrc: editing one then
    // only re-runs what actually depends on it, and IntelliJ imports it as a separate,
    // properly-typed Gradle project.
    includeBuild("build-logic")
}

plugins {
    // Lets Gradle download a matching JDK on its own when the required toolchain (Java 25) is not
    // installed locally. Without this, a machine with only a newer JDK fails with
    // "No matching toolchain found".
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "CraftEngineConverter"

// Module layout is identical to the Maven one; Gradle derives the directories from the paths.
include(
    ":API",
    ":Common",
    ":Hooks",
    ":Hooks:PacketEvent",
    ":Hooks:PlaceholderAPI",
    ":Hooks:Nexo",
    ":Hooks:ItemsAdder",
    ":Plugin",
)

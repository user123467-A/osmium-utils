pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/") { name = "FabricMC" }
        maven("https://maven.neoforged.net/releases/") { name = "NeoForged" }
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
        maven("https://maven.kikugie.dev/snapshots") { name = "KikuGie Snapshots" }
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10.1"
    id("dev.kikugie.loom-back-compat") version "0.4.3"
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

stonecutter {
    create(rootProject) {
        // One node per version group and loader: "<group>-<loader>", built against the Minecraft version given.
        fun node(group: String, loader: String, version: String = group) =
            version("$group-$loader", version).buildscript("build.$loader.gradle.kts")
        node("1.21.1", "fabric")
        node("1.21.1", "neoforge")
        node("1.21.3", "fabric")
        node("1.21.3", "neoforge")
        node("1.21.4", "fabric")
        node("1.21.4", "neoforge")
        node("1.21.5", "fabric")
        node("1.21.5", "neoforge")
        node("1.21.8", "fabric")
        node("1.21.8", "neoforge")
        node("1.21.10", "fabric")
        node("1.21.10", "neoforge")
        node("1.21.11", "fabric")
        node("1.21.11", "neoforge")
        node("26.1", "fabric")
        node("26.1", "neoforge", "26.1.2")
        node("26.2", "fabric")
        node("26.2", "neoforge")
        node("26.3", "fabric")
        node("26.3", "neoforge")
        node("26.4", "fabric")
        node("26.4", "neoforge")
        vcsVersion = "26.3-fabric"
    }
}

rootProject.name = "osmium-utils"

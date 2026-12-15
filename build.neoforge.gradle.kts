import dev.kikugie.stonecutter.controller.task.StonecutterTaskMutexService

plugins {
    id("net.neoforged.moddev") version "2.0.150"
    id("com.modrinth.minotaur") version "2.10.0"
}

version = "${sc.properties["mod.version"]}+${sc.current.version}"
base.archivesName = "${sc.properties["mod.id"]}-neoforge"

val requiredJava = when {
    sc.current.parsed >= "26.1" -> JavaVersion.VERSION_25
    else -> JavaVersion.VERSION_21
}

neoForge {
    version = sc.properties["deps.neo_loader"]

    mods {
        register(sc.properties["mod.id"]) {
            sourceSet(sourceSets.main.get())
        }
    }

    runs {
        register("client") {
            gameDirectory = file("../../run/")
            client()
        }
        // Dev-only: runs platform.SmokeTest (see that class).
        register("smoke") {
            gameDirectory = file("../../run/")
            client()
            systemProperty("osmiumutils.smoketest", project.name)
        }
    }
}

java {
    targetCompatibility = requiredJava
    sourceCompatibility = requiredJava
    toolchain {
        languageVersion = JavaLanguageVersion.of(requiredJava.majorVersion)
    }
}

tasks {
    processResources {
        val props = mapOf(
            "id" to sc.properties["mod.id"],
            "name" to sc.properties["mod.name"],
            "version" to sc.properties["mod.version"],
            "minecraft" to sc.properties["mod.mc_compat"],
            // Newer NeoForge warns about logoFile on every start; older ones only know logoFile.
            "icon_key" to sc.properties["neo.icon_key"],
        )
        props.forEach { (k, v) -> inputs.property(k, v) }
        filesMatching("META-INF/neoforge.mods.toml") { expand(props) }
        // Lists only the mixin classes active in this version's source (Stonecutter comments out the others).
        dependsOn("stonecutterGenerate")
        outputs.upToDateWhen { false } // the mixin list depends on the Java sources, which aren't inputs here
        val javaDirs = sourceSets.main.get().java.srcDirs
        filesMatching("*.mixins.json") {
            // <feature>.mixins.json lists the classes in <feature>/mixin.
            val pkg = name.removeSuffix(".mixins.json")
            val mixins = javaDirs.flatMap { it.resolve("$pkg/mixin").listFiles()?.toList() ?: emptyList() }
                .filter { f -> f.name.endsWith(".java") && Regex("(?s)/\\*.*?\\*/").replace(f.readText(), "").lines().any { it.startsWith("@Mixin(") } }
                .map { "\"${it.nameWithoutExtension}\"" }.sorted()
            expand("java" to "JAVA_${requiredJava.majorVersion}", "mixins" to mixins.joinToString(", ", "[", "]"))
        }
        exclude("fabric.mod.json")
    }

    named("createMinecraftArtifacts") {
        dependsOn("stonecutterGenerate")
        usesService(StonecutterTaskMutexService.create(gradle, name))
    }

    withType<Jar> {
        from(rootProject.file("LICENSE"))
        exclude("platform/SmokeTest*")
    }

    register<Copy>("buildAndCollect") {
        group = "build"
        description = "Builds the mod jar and copies it to build/libs/{mod version}/ at the root"
        from(jar.flatMap { it.archiveFile })
        into(rootProject.layout.buildDirectory.dir("libs/${sc.properties["mod.version"]}"))
    }
}

// Modrinth upload: `./gradlew modrinth` uploads every version and loader (`"<node>:modrinth"` for one).
// The token comes from the MODRINTH_TOKEN environment variable and is never stored in the project.
// Add -Pmodrinth.dryRun to check what would be sent without uploading anything.
modrinth {
    token = providers.environmentVariable("MODRINTH_TOKEN").orElse(providers.gradleProperty("modrinth.dryRun").map { "dry-run" })
    projectId = providers.gradleProperty("modrinth.project").orElse("df6p2eYA")
    versionNumber = "${sc.properties["mod.version"]}+${sc.current.version}-neoforge"
    versionName = "Osmium Utils ${sc.properties["mod.version"]} (NeoForge ${sc.current.version})"
    versionType = if (sc.properties["deps.neo_loader"].contains("beta")) "beta" else "release"
    uploadFile.set(tasks.jar)
    gameVersions.set((sc.properties.raw("mod.mc_releases").content as List<*>).map { it.toString() })
    loaders.add("neoforge")
    changelog = rootProject.file("CHANGELOG.md").readText().substringAfter("## ").substringAfter("\n").substringBefore("\n## ").trim()
    debugMode = providers.gradleProperty("modrinth.dryRun").isPresent
}

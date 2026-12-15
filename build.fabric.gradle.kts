plugins {
    // Applies the right Loom for the Minecraft version (remapping before 26.1, plain after)
    id("dev.kikugie.loom-back-compat")
    id("com.modrinth.minotaur") version "2.10.0"
}

version = "${sc.properties["mod.version"]}+${sc.current.version}"
base.archivesName = "${sc.properties["mod.id"]}-fabric"

val requiredJava: JavaVersion = when {
    sc.current.parsed >= "26.1" -> JavaVersion.VERSION_25
    else -> JavaVersion.VERSION_21
}

dependencies {
    minecraft("com.mojang:minecraft:${sc.current.version}")
    loomx.applyMojangMappings()
    modImplementation("net.fabricmc:fabric-loader:${sc.properties["deps.fabric_loader"]}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"]}")
}

loom {
    runConfigs.all {
        runDirectory = rootProject.file("run")
    }
    // Dev-only: runs platform.SmokeTest (see that class).
    runs.register("smoke") {
        client()
        runDir = "../../run"
        vmArg("-Dosmiumutils.smoketest=${project.name}")
    }
}

// In-game tests (src/gametest) only run on the newest Fabric version: older Fabric API has no client game tests.
if (sc.current.version == sc.properties["test.version"]) {
    fabricApi {
        configureTests {
            createSourceSet = true
            modId = "osmiumutils-test"
            enableGameTests = false
            enableClientGameTests = true
            eula = true
        }
    }
    // The tests aren't version-conditioned, so they're read straight from the root folder.
    sourceSets.named("gametest") {
        java.setSrcDirs(listOf(rootProject.file("src/gametest/java")))
        resources.setSrcDirs(listOf(rootProject.file("src/gametest/resources")))
    }
    // -PextraMods=<jar>;<jar> runs the tests with other mods installed too (e.g. Osmium PvP Utils, to check they work together).
    findProperty("extraMods")?.let { mods ->
        tasks.matching { it.name == "runClientGameTest" }.configureEach {
            (this as JavaExec).jvmArgs("-Dfabric.addMods=$mods")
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
            "java" to requiredJava.majorVersion,
        )
        props.forEach { (k, v) -> inputs.property(k, v) }
        filesMatching("fabric.mod.json") { expand(props) }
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
        exclude("META-INF/neoforge.mods.toml")
    }

    withType<Jar> {
        from(rootProject.file("LICENSE"))
        exclude("platform/SmokeTest*")
    }

    register<Copy>("buildAndCollect") {
        group = "build"
        description = "Builds the mod jar and copies it to build/libs/{mod version}/ at the root"
        from(loomx.modJar.flatMap { it.archiveFile })
        into(rootProject.layout.buildDirectory.dir("libs/${sc.properties["mod.version"]}"))
    }
}

// Modrinth upload: `./gradlew modrinth` uploads every version and loader (`"<node>:modrinth"` for one).
// The token comes from the MODRINTH_TOKEN environment variable and is never stored in the project.
// Add -Pmodrinth.dryRun to check what would be sent without uploading anything.
modrinth {
    token = providers.environmentVariable("MODRINTH_TOKEN").orElse(providers.gradleProperty("modrinth.dryRun").map { "dry-run" })
    projectId = providers.gradleProperty("modrinth.project").orElse("df6p2eYA")
    versionNumber = "${sc.properties["mod.version"]}+${sc.current.version}-fabric"
    versionName = "Osmium Utils ${sc.properties["mod.version"]} (Fabric ${sc.current.version})"
    versionType = "release"
    uploadFile.set(loomx.modJar)
    gameVersions.set((sc.properties.raw("mod.mc_releases").content as List<*>).map { it.toString() })
    loaders.add("fabric")
    changelog = rootProject.file("CHANGELOG.md").readText().substringAfter("## ").substringAfter("\n").substringBefore("\n## ").trim()
    debugMode = providers.gradleProperty("modrinth.dryRun").isPresent
    dependencies { required.project("fabric-api") }
}

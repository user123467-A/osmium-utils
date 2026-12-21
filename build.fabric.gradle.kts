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
            // osmiumutils.<feature>.mixins.json lists the classes in <feature>/mixin.
            val pkg = name.removePrefix("osmiumutils.").removeSuffix(".mixins.json")
            val mixins = javaDirs.flatMap { it.resolve("$pkg/mixin").listFiles()?.toList() ?: emptyList() }
                .filter { f -> f.name.endsWith(".java") && Regex("(?s)/\\*.*?\\*/").replace(f.readText(), "").lines().any { it.startsWith("@Mixin(") } }
                .map { "\"${it.nameWithoutExtension}\"" }.sorted()
            expand("java" to "JAVA_${requiredJava.majorVersion}", "mixins" to mixins.joinToString(", ", "[", "]"))
        }
        exclude("META-INF/neoforge.mods.toml")
    }

    withType<Jar> {
        from(rootProject.file("LICENSE"))
        if (name != "smokeJar") exclude("platform/SmokeTest*")
    }
}

// Test runs make no sound: OpenAL gets no output device.
tasks.withType<JavaExec>().configureEach { environment("ALSOFT_DRIVERS", "null") }

// The jar for all 1.21.x or 26.x versions that this one ends up in (bundle.gradle.kts).
val modVersion = sc.properties["mod.version"]
val bundleLabel = if (sc.current.parsed >= "26.1") "26.x" else "1.21.x"
val bundleTask = ":bundleFabric" + bundleLabel.removeSuffix(".x").replace(".", "")
val bundleJar = rootProject.layout.buildDirectory.file("libs/$modVersion/${sc.properties["mod.id"]}-fabric-$modVersion+$bundleLabel.jar")

// `"<node>:bundleSmoke"` runs the smoke test in the real game (not the dev setup) with the bundled jar, as players get it.
// SmokeTest isn't in release jars, so it comes along as a tiny extra mod. -PbundleWith=<jar>;<jar> adds other mods.
val smokeDir = layout.buildDirectory.dir("smoke")
val smokeJar = tasks.register<Jar>("smokeJar") {
    archiveClassifier = "smoke-dev"
    destinationDirectory = smokeDir
    from(sourceSets.main.map { it.output.classesDirs }) { include("platform/SmokeTest*") }
    val json = smokeDir.map { it.file("fabric.mod.json") }
    doFirst { json.get().asFile.writeText("""{"schemaVersion": 1, "id": "osmiumutils-smoke", "version": "1.0.0"}""") }
    from(json)
    dependsOn("classes")
}
val smokeModJar = if (sc.current.parsed >= "26.1") smokeJar else tasks.register<net.fabricmc.loom.task.RemapJarTask>("smokeModJar") {
    inputFile = smokeJar.flatMap { it.archiveFile }
    archiveClassifier = "smoke"
    destinationDirectory = smokeDir
    classpath.from(sourceSets.main.map { it.compileClasspath }, sourceSets.main.map { it.output.classesDirs })
    addNestedDependencies = false
}
val smokeMods = configurations.create("smokeMods") { isTransitive = false }
dependencies { smokeMods("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"]}") }
tasks.register<net.fabricmc.loom.task.prod.ClientProductionRunTask>("bundleSmoke") {
    dependsOn(bundleTask)
    outputs.upToDateWhen { false }
    mods.setFrom(bundleJar, smokeMods) // setFrom: Loom puts this version's own jar in by itself, which would hide a broken bundle
    findProperty("bundleWith")?.let { mods.from(it.toString().split(";")) }
    mods.from(smokeModJar)
    runDir = rootProject.layout.projectDirectory.dir("run/bundle/${project.name}")
    jvmArgs.add("-Dosmiumutils.smoketest=${project.name}")
    doFirst {
        // No sound (this task can't set ALSOFT_DRIVERS).
        val options = runDir.get().asFile.apply { mkdirs() }.resolve("options.txt")
        val lines = if (options.exists()) options.readLines().filter { !it.startsWith("soundCategory_master:") } else emptyList()
        options.writeText((lines + "soundCategory_master:0.0").joinToString("\n"))
    }
}

// Modrinth upload: `./gradlew modrinth` uploads the four bundled jars (1.21.x and 26.x for each loader), each
// from the node of its newest Minecraft version; the other nodes upload nothing.
// The token comes from the MODRINTH_TOKEN environment variable and is never stored in the project.
// Add -Pmodrinth.dryRun to check what would be sent without uploading anything.
modrinth {
    token = providers.environmentVariable("MODRINTH_TOKEN").orElse(providers.gradleProperty("modrinth.dryRun").map { "dry-run" })
    projectId = providers.gradleProperty("modrinth.project").orElse("df6p2eYA")
    versionNumber = "$modVersion+$bundleLabel-fabric"
    versionName = "Osmium Utils $modVersion (Fabric $bundleLabel)"
    versionType = "release"
    uploadFile.set(bundleJar)
    @Suppress("UNCHECKED_CAST")
    gameVersions.set(rootProject.extra["releases-fabric-$bundleLabel"] as List<String>)
    loaders.add("fabric")
    changelog = rootProject.file("CHANGELOG.md").readText().substringAfter("## ").substringAfter("\n").substringBefore("\n## ").trim()
    debugMode = providers.gradleProperty("modrinth.dryRun").isPresent
    dependencies { required.project("fabric-api") }
}
tasks.modrinth {
    dependsOn(bundleTask)
    val uploads = project.name in setOf("1.21.11-fabric", "26.4-fabric")
    onlyIf { uploads }
}

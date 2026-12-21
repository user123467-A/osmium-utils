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
            // osmiumutils.<feature>.mixins.json lists the classes in <feature>/mixin.
            val pkg = name.removePrefix("osmiumutils.").removeSuffix(".mixins.json")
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
        if (name != "smokeJar") exclude("platform/SmokeTest*")
    }
}

// Test runs make no sound: OpenAL gets no output device.
tasks.withType<JavaExec>().configureEach { environment("ALSOFT_DRIVERS", "null") }

// The jar for all 1.21.x or 26.x versions that this one ends up in (bundle.gradle.kts).
val modVersion = sc.properties["mod.version"]
val bundleLabel = if (sc.current.parsed >= "26.1") "26.x" else "1.21.x"
val bundleTask = ":bundleNeoforge" + bundleLabel.removeSuffix(".x").replace(".", "")
val bundleJar = rootProject.layout.buildDirectory.file("libs/$modVersion/${sc.properties["mod.id"]}-neoforge-$modVersion+$bundleLabel.jar")

// BundleLocator (src/bundle) is compiled here, against the oldest NeoForge, and goes into both NeoForge bundles.
if (project.name == "1.21.1-neoforge") {
    val bundle = sourceSets.create("bundle") {
        java.setSrcDirs(listOf(rootProject.file("src/bundle/java")))
        resources.setSrcDirs(emptyList<File>())
    }
    neoForge.addModdingDependenciesTo(bundle)
}

// `"<node>:bundleSmoke"` runs the smoke test with the bundled jar in the mods folder and none of this project's classes.
// SmokeTest isn't in release jars, so this version's jar inside is swapped for one with it. -PbundleWith=<jar>;<jar> adds other mods.
val bundleRun = sourceSets.create("bundleRun") {
    java.setSrcDirs(emptyList<File>())
    resources.setSrcDirs(emptyList<File>())
}
neoForge.addModdingDependenciesTo(bundleRun)
val smokeDir = layout.buildDirectory.dir("smoke")
val smokeJar = tasks.register<Jar>("smokeJar") {
    archiveFileName = tasks.jar.flatMap { it.archiveFileName }
    destinationDirectory = smokeDir
    from(sourceSets.main.map { it.output })
}
val smokeBundle = tasks.register<Jar>("smokeBundle") {
    dependsOn(bundleTask)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE // the LICENSE every jar task adds
    archiveFileName = "bundle-smoke.jar"
    destinationDirectory = smokeDir
    val inner = tasks.jar.flatMap { it.archiveFileName }.get()
    from(zipTree(bundleJar)) { exclude("META-INF/MANIFEST.MF", "META-INF/bundle/*/$inner") }
    from(smokeJar) { into("META-INF/bundle/${sc.properties["mod.id"]}") }
    manifest { attributes("Automatic-Module-Name" to "${sc.properties["mod.id"]}.bundle") }
}
val bundleRunDir = rootProject.file("run/bundle/${project.name}")
val bundleMods = tasks.register<Sync>("bundleSmokeMods") {
    from(smokeBundle)
    findProperty("bundleWith")?.let { from(it.toString().split(";")) }
    into(bundleRunDir.resolve("mods"))
}
neoForge.runs.register("bundleSmoke") {
    client()
    gameDirectory = bundleRunDir
    sourceSet = bundleRun
    loadedMods = emptySet()
    systemProperty("osmiumutils.smoketest", project.name)
    taskBefore(bundleMods)
}

// Modrinth upload: `./gradlew modrinth` uploads the four bundled jars (1.21.x and 26.x for each loader), each
// from the node of its newest Minecraft version; the other nodes upload nothing.
// The token comes from the MODRINTH_TOKEN environment variable and is never stored in the project.
// Add -Pmodrinth.dryRun to check what would be sent without uploading anything.
modrinth {
    token = providers.environmentVariable("MODRINTH_TOKEN").orElse(providers.gradleProperty("modrinth.dryRun").map { "dry-run" })
    projectId = providers.gradleProperty("modrinth.project").orElse("df6p2eYA")
    versionNumber = "$modVersion+$bundleLabel-neoforge"
    versionName = "Osmium Utils $modVersion (NeoForge $bundleLabel)"
    versionType = "release"
    uploadFile.set(bundleJar)
    @Suppress("UNCHECKED_CAST")
    gameVersions.set(rootProject.extra["releases-neoforge-$bundleLabel"] as List<String>)
    loaders.add("neoforge")
    changelog = rootProject.file("CHANGELOG.md").readText().substringAfter("## ").substringAfter("\n").substringBefore("\n## ").trim()
    debugMode = providers.gradleProperty("modrinth.dryRun").isPresent
}
tasks.modrinth {
    dependsOn(bundleTask)
    val uploads = project.name in setOf("1.21.11-neoforge", "26.4-neoforge")
    onlyIf { uploads }
}

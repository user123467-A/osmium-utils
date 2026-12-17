// One jar for several Minecraft versions. `./gradlew bundle` makes all four in build/libs/<version>/:
// <id>-<loader>-<version>+1.21.x.jar and +26.x.jar for Fabric and NeoForge. Each holds the finished jars of its versions:
// - Fabric Loader itself loads the one inside (META-INF/jars) whose "minecraft" range fits the running game.
// - NeoForge can't choose by Minecraft version, so BundleLocator (src/bundle) does it, using META-INF/bundle/<id>/index.txt
//   (<id> in the path since newer NeoForge reads the files of all such mods as one).

// stonecutter.properties.toml as section -> key -> raw value ("" is the top)
val sections = mutableMapOf<String, MutableMap<String, String>>()
var section = ""
file("stonecutter.properties.toml").readLines().map { it.trim() }.forEach { line ->
    if (line.startsWith("[")) section = line.removeSurrounding("[", "]").replace("\"", "")
    else if ('=' in line) sections.getOrPut(section) { mutableMapOf() }[line.substringBefore('=').trim()] = line.substringAfter('=').trim()
}
fun prop(section: String, key: String) = sections[section]?.get(key)?.removeSurrounding("\"")

val id = prop("", "mod.id")!!
val modName = prop("", "mod.name")!!
val modVersion = prop("", "mod.version")!!
val repo = "https://github.com/user123467-A/osmium-utils"
val icon = "assets/myutils/icon.png"
val description = Regex("\"description\": \"(.*)\"").find(file("src/main/resources/fabric.mod.json").readText())!!.groupValues[1]
val outDir = layout.buildDirectory.dir("libs/$modVersion")
val all = tasks.register("bundle") {
    group = "build"
    this.description = "Makes the jars that work on several Minecraft versions"
}

fun bundle(loader: String, label: String, java: Int, groups: List<String>) {
    val taskName = "bundle" + loader.replaceFirstChar { it.uppercase() } + label.removeSuffix(".x").replace(".", "")
    // NeoForge 26.1 is built against 26.1.2, which is also in its file name.
    val jars = groups.map { g ->
        val mc = if (loader == "neoforge" && g == "26.1") "26.1.2" else g
        file("versions/$g-$loader/build/libs/$id-$loader-$modVersion+$mc.jar")
    }
    val ranges = groups.map { prop("$loader.$it", "mod.mc_compat")!! }
    // Game versions for the Modrinth upload, read by the node build scripts.
    extra["releases-$loader-$label"] = groups.flatMap { g ->
        (prop("$loader.$g", "mod.mc_releases") ?: prop(g, "mod.mc_releases")!!).removeSurrounding("[", "]").split(",").map { it.trim().removeSurrounding("\"") }
    }
    val texts = if (loader == "fabric") mapOf("fabric.mod.json" to """
        {
        	"schemaVersion": 1,
        	"id": "$id-bundle",
        	"version": "$modVersion",
        	"name": "$modName (all $label)",
        	"description": "$description",
        	"authors": ["Not_osmium"],
        	"contact": {"homepage": "$repo", "sources": "$repo", "issues": "$repo/issues"},
        	"license": "MIT",
        	"icon": "$icon",
        	"environment": "client",
        	"jars": [${jars.joinToString(", ") { "{\"file\": \"META-INF/jars/${it.name}\"}" }}],
        	"depends": {
        		"minecraft": ${ranges.joinToString(", ", "[", "]") { "\"$it\"" }},
        		"java": ">=$java",
        		"$id": "$modVersion"
        	},
        	"custom": {"modmenu": {"badges": ["library"]}}
        }
    """.trimIndent()) else mapOf(
        // "<first version> <jar>", oldest first. The jar's own neoforge.mods.toml has the exact range.
        "META-INF/bundle/$id/index.txt" to jars.zip(ranges).joinToString("\n") { (jar, range) -> "${range.drop(1).substringBefore(',')} ${jar.name}" },
        "META-INF/services/net.neoforged.neoforgespi.locating.IDependencyLocator" to "$id.bundle.BundleLocator",
        // Only for launchers and websites that read the file's name and icon; NeoForge doesn't load this jar as a mod.
        "META-INF/neoforge.mods.toml" to """
            modLoader = "javafml"
            loaderVersion = "[1,)"
            license = "MIT"
            issueTrackerURL = "$repo/issues"

            [[mods]]
            modId = "${id}_bundle"
            displayName = "$modName"
            version = "$modVersion"
            authors = "Not_osmium"
            description = "$description"
            logoFile = "$icon"
            displayURL = "$repo"
        """.trimIndent(),
    )
    val textDir = layout.buildDirectory.dir("bundle/$taskName")
    val write = tasks.register("${taskName}Texts") {
        inputs.property("texts", texts)
        outputs.dir(textDir)
        doLast {
            textDir.get().asFile.deleteRecursively()
            texts.forEach { (path, text) -> textDir.get().file(path).asFile.apply { parentFile.mkdirs() }.writeText(text) }
        }
    }
    val task = tasks.register<Jar>(taskName) {
        group = "build"
        this.description = "Packs the $loader jars for $label into one"
        dependsOn(groups.map { ":$it-$loader:assemble" })
        archiveFileName = "$id-$loader-$modVersion+$label.jar"
        destinationDirectory = outDir
        from(write)
        from("LICENSE")
        from("src/main/resources") { include(icon) }
        from(jars) { into(if (loader == "fabric") "META-INF/jars" else "META-INF/bundle/$id") }
        if (loader == "neoforge") {
            dependsOn(":1.21.1-neoforge:bundleClasses")
            from("versions/1.21.1-neoforge/build/classes/java/bundle")
            manifest { attributes("Automatic-Module-Name" to "$id.bundle") }
        }
        doFirst { jars.forEach { check(it.isFile) { "missing $it" } } }
    }
    all.configure { dependsOn(task) }
}
val old = listOf("1.21.1", "1.21.3", "1.21.4", "1.21.5", "1.21.8", "1.21.10", "1.21.11")
val new = listOf("26.1", "26.2", "26.3", "26.4")
for (loader in listOf("fabric", "neoforge")) {
    bundle(loader, "1.21.x", 21, old)
    bundle(loader, "26.x", 25, new)
}

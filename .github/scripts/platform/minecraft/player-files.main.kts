@file:Import("../../json-support.main.kts", "../../release-support.main.kts", "../../player-release-support.main.kts")

// What player-release.main.kts has to know about the files for Minecraft players: the version inside a mod, and the other
// mods it was tested with, which the release notes end with. GitHub gets a table of all files, a store the list of its own.
//
// Besides the product's name, platform and stores, stores.json names each loader, the mods it needs, and the other mods it
// is tested with: their name, the key of the tested version in the version catalog of each Minecraft version, and the
// oldest version that works if older ones are known not to.

/**
 * Another mod a file is tested with.
 *
 * @property name The name its developers use, in every language.
 * @property version The tested version.
 * @property minimum The oldest version that works, or null when no version is known not to.
 */
class TestedMod(val name: String, val version: String, val minimum: String?)

/**
 * The mods stores.json names for a loader, by name, with the versions the catalog of a Minecraft version gives them.
 *
 * @param mods What stores.json says about them.
 * @param catalog The content of the version catalog.
 * @param game The Minecraft version.
 */
fun testedMods(mods: List<Map<*, *>>, catalog: String, game: String): List<TestedMod> = mods.map { mod ->
    val key = mod["version"].toString()
    val line = checkNotNull(Regex("(?m)^${Regex.escape(key)}\\s*=\\s*\"([^\"]+)\"").find(catalog)) { "The version catalog of Minecraft $game has no $key" }
    // A file name carries the Minecraft version and the loader too, such as 1.20.1-1.8.0 or 1.5.4-neoforge+mc1.21.1.
    val version = Regex("\\d+(\\.\\d+)+(?=[-+]|$)").matchAt(line.groupValues[1].removePrefix("$game-"), 0)?.value
    TestedMod(mod["name"].toString(), checkNotNull(version) { "$key of Minecraft $game is no version players know: ${line.groupValues[1]}" }, mod["minimum"]?.toString())
}.sortedBy { it.name.lowercase() }

/**
 * Adds what was tested to the release notes, at the end of the English and of the Chinese text.
 *
 * @param notes The release notes. The Chinese text starts at the first heading in Chinese.
 * @param mods The tested mods; without any the notes stay as they are.
 * @param tested Shows their versions as Markdown, given the word for a mod in the language of the text.
 */
fun withTestedMods(notes: String, mods: List<TestedMod>, tested: (heading: String) -> String): String {
    if (mods.isEmpty()) return notes
    val limits = mods.filter { it.minimum != null }.map { it.name to it.minimum }.distinct()
    fun section(title: String, heading: String, text: String, except: String, end: String, limit: (String, String?) -> String): String = "### $title\n\n${tested(heading)}\n\n$text" + if (limits.isEmpty()) end else limits.joinToString("\n", "$except\n\n") { (name, minimum) -> "- ${limit(name, minimum)}" }
    val english = section("Tested with", "Mod", "You do not need exactly these versions. Other versions may work too", ", except:", ".") { name, minimum -> "$name older than $minimum" }
    val chinese = section("測試過的模組", "模組", "不需要安裝完全相同的版本，其他版本也可能可以使用", "，但不支援：", "") { name, minimum -> "$name 低於 $minimum 的版本" }
    val start = Regex("(?m)^### .*[\u3400-\u9FFF]").find(notes)?.range?.first ?: return "$notes\n$english\n"
    return listOf(notes.substring(0, start), english, notes.substring(start), chinese).filter { it.isNotBlank() }.joinToString("\n\n") { it.trim('\n') } + "\n"
}

/** The tested mods of several files as a table with one column for each file. The first column has the [heading]. */
fun testedTable(heading: String, files: List<Pair<String, List<TestedMod>>>): String {
    val names = files.flatMap { (_, mods) -> mods.map { it.name } }.distinct().sortedBy { it.lowercase() }
    val rows = names.map { name -> listOf(name) + files.map { (_, mods) -> mods.firstOrNull { it.name == name }?.version ?: "–" } }
    return (listOf(listOf(heading) + files.map { it.first }, List(files.size + 1) { "---" }) + rows).joinToString("\n") { it.joinToString(" | ", "| ", " |") }
}

/** The version a mod loader reads from a JAR. */
fun modVersion(entries: Map<String, ByteArray>, loader: String): String? = when (loader) {
    "fabric" -> entries["fabric.mod.json"]?.let { (parseJson(it.decodeToString()) as Map<*, *>)["version"].toString() }
    "forge", "neoforge" -> entries[if (loader == "forge") "META-INF/mods.toml" else "META-INF/neoforge.mods.toml"]
        ?.let { Regex("(?m)^version\\s*=\\s*\"([^\"]*)\"").find(it.decodeToString())?.groupValues?.get(1) }
    else -> error("Unknown loader: $loader")
}

/** The files of the Minecraft mod. */
class MinecraftPlayerFiles : PlayerPlatform {
    override val stores = setOf("modrinth", "curseforge")

    override fun describe(file: BuiltFile): Map<String, Any?> {
        val loader = loader(file)
        check(loader in file.product["loaders"] as Map<*, *>) { "${file.directory}/stores.json does not describe the loader $loader" }
        val full = "${file.version}+${game(file)}-$loader"
        check(modVersion(file.entries, loader) == full) { "${file.name} says its version is ${modVersion(file.entries, loader)}, expected $full" }
        return mapOf("version" to full, "minecraft" to game(file), "loader" to loader)
    }

    override fun pageNotes(notes: String, files: List<BuiltFile>): String {
        val tested = files.map { "${game(it)} ${description(it)["name"]}" to tested(it) }
        return withTestedMods(notes, tested.flatMap { it.second }) { heading -> testedTable(heading, tested) }
    }

    override fun fileNotes(notes: String, file: BuiltFile): String {
        val mods = tested(file)
        return withTestedMods(notes, mods) { mods.joinToString("\n") { "- ${it.name} ${it.version}" } }
    }

    private fun loader(file: BuiltFile): String = file.attributes["loader"].toString()

    private fun game(file: BuiltFile): String = file.attributes["minecraft-version"].toString().removePrefix("v")

    /** What stores.json says about the loader of a file. */
    private fun description(file: BuiltFile): Map<*, *> = (file.product["loaders"] as Map<*, *>)[loader(file)] as Map<*, *>

    private fun tested(file: BuiltFile): List<TestedMod> {
        val mods = description(file)["tested"] ?: return emptyList()
        return testedMods(objects(mods), file.root.resolve("gradle/platform/minecraft/v${game(file)}/versions.toml").readText(), game(file))
    }
}

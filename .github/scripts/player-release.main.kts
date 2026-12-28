#!/usr/bin/env kotlinr
@file:Import("json-support.main.kts", "release-support.main.kts")

// Publishes the files players install to GitHub Releases, and to the stores their product names: Modrinth and CurseForge.
//
// The list players.sha256 that stage writes names every file with its hash. Its own SHA-256 identifies the approved files;
// every later step takes it and refuses anything else.
//
// Usage: kotlinr player-release.main.kts <command> --name value ...
//
// stage       Compares two builds of the files of every target that ships to players, checks the version inside each file,
//             and writes them next to the release notes: the changelog section of the released version, followed by the
//             versions of other mods it was tested with. GitHub gets a table of all files, a store the list of its own file.
//             --plan <file> --first <folder with <target>/players> --second <folder> --root <checkout> --commit <SHA>
//             --repository <owner/name> --to <folder>
// github      Creates one GitHub Release for each version line with all its files. The tag must exist.
//             --files <folder> --digest <SHA-256> --repository <owner/name>; GITHUB_TOKEN
// modrinth    Creates one version for each file of a product that names Modrinth.
//             --files <folder> --digest <SHA-256>; MODRINTH_TOKEN
// begin-curseforge
//             Writes down that an upload to CurseForge begins; fails when an earlier one never ended. CurseForge offers no
//             way to ask which files exist, so the record names those uploaded. Save it before the upload and after it.
//             --record <file>
// curseforge  Uploads each file of a product that names CurseForge, unless the record names the file.
//             --files <folder> --digest <SHA-256> --record <file>; CURSEFORGE_TOKEN
//
// github, modrinth and curseforge can be repeated after a failure: what is already published is checked and left alone.
// stage writes the outputs digest and stores, the names of the stores any of the products uses. For tests, --api replaces the server's address.
//
// stores.json in the folder of the version line gives the product's name, the platform it runs on, its project on each
// store it uses, which may be none, the mods each loader needs, and the other mods it is tested with: their name, the key
// of the tested version in the version catalog of each Minecraft version, and the oldest version that works if older ones
// are known not to.

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.net.http.HttpRequest
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** The list of the files with their hashes. */
val listName = "players.sha256"

/** The description of a release that stage writes for the later steps. */
val releaseName = "release.json"

/** The stores this script can publish to. */
val knownStores = setOf("modrinth", "curseforge")

/** The release notes for the page with all files. The notes of one file are named after it, see [fileNotesName]. */
val notesName = "notes.md"

/** The name of the release notes of one file. */
fun fileNotesName(file: String): String = "$file.md"

/**
 * The text for players about one version.
 *
 * - Takes the section of the version from the changelog, without its heading and without empty subsections.
 * - Joins wrapped lines, because some sites show every line break. Chinese text is joined without a space.
 * - Points relative links to the files of the released commit.
 *
 * @param changelog The content of the changelog.
 * @param version The released version.
 * @param folder The folder of the changelog, relative to the repository.
 * @param address The address of a file in the released commit without its path, for links and for images.
 * @return The text as Markdown.
 */
fun releaseNotes(changelog: String, version: String, folder: String, address: (image: Boolean) -> String): String {
    val lines = changelog.lines()
    val start = lines.indexOfFirst { Regex("## ${Regex.escape(version)} - \\d{4}-\\d{2}-\\d{2}\\s*").matches(it) }
    check(start >= 0) { "$folder/CHANGELOG.md has no dated section for $version" }
    val section = lines.drop(start + 1).takeWhile { !it.startsWith("## ") }
    val subsections = mutableListOf<Pair<String, MutableList<String>>>()
    section.forEach { line -> if (line.startsWith("### ")) subsections += line.trim() to mutableListOf() else subsections.lastOrNull()?.second?.add(line) }
    val text = subsections.filter { (_, content) -> content.any { it.isNotBlank() } }.joinToString("\n\n") { (title, content) -> "$title\n\n${joinLines(content)}" }
    check(text.isNotEmpty()) { "The section $version of $folder/CHANGELOG.md is empty" }
    return text.replace(Regex("(!?)(\\[[^\\]]*])\\(([^)\\s]+)\\)")) { link ->
        val (image, label, target) = link.destructured
        if (target.startsWith("#") || Regex("[a-z]+:.*").matches(target)) return@replace link.value
        val path = File("/$folder/${target.substringBefore('#')}").normalize().invariantSeparatorsPath.substringAfter('/')
        val anchor = target.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" }
        "$image$label(${address(image.isNotEmpty())}/$path$anchor)"
    } + "\n"
}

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

/** Joins the lines of each paragraph and list item. Code blocks stay as they are. */
fun joinLines(lines: List<String>): String {
    val joined = mutableListOf<String>()
    var code = false
    lines.forEach { line ->
        val fence = line.trimStart().startsWith("```")
        val previous = joined.lastOrNull()
        when {
            fence || code || line.isBlank() || previous.isNullOrBlank() || previous.trimStart().startsWith("```") || Regex("\\s*([-*+]|\\d+\\.|\\||>).*").matches(line) ->
                joined += line.trimEnd()
            else -> joined[joined.lastIndex] = previous + (if (needsSpace(previous.last(), line.trim().first())) " " else "") + line.trim()
        }
        if (fence) code = !code
    }
    return joined.joinToString("\n").trim('\n').replace(Regex("\n{3,}"), "\n\n")
}

/** Whether a line break between two characters stands for a space. Chinese text has none; next to a Latin word it does. */
fun needsSpace(before: Char, after: Char): Boolean {
    fun punctuation(char: Char) = char in '\u3000'..'\u303F' || char in '\uFF00'..'\uFFEF'
    fun chinese(char: Char) = char in '\u3400'..'\u9FFF'
    return !punctuation(before) && !punctuation(after) && !(chinese(before) && chinese(after))
}

/** The entries of a JAR by name, with the names of the JARs inside it. */
fun jarEntries(jar: ByteArray): Map<String, ByteArray> = ZipInputStream(ByteArrayInputStream(jar)).use { zip ->
    generateSequence { zip.nextEntry }.associate { it.name to if (it.name.endsWith(".jar")) ByteArray(0) else zip.readBytes() }
}

/** The version a mod loader reads from a JAR. */
fun modVersion(entries: Map<String, ByteArray>, loader: String): String? = when (loader) {
    "fabric" -> entries["fabric.mod.json"]?.let { (parseJson(it.decodeToString()) as Map<*, *>)["version"].toString() }
    "forge", "neoforge" -> entries[if (loader == "forge") "META-INF/mods.toml" else "META-INF/neoforge.mods.toml"]
        ?.let { Regex("(?m)^version\\s*=\\s*\"([^\"]*)\"").find(it.decodeToString())?.groupValues?.get(1) }
    else -> error("Unknown loader: $loader")
}

fun stage(options: Map<String, String>) {
    val target = File(options.required("to"))
    check(!target.exists()) { "$target already exists" }
    val repository = options.required("repository")
    val commit = options.required("commit")
    val summary = StringBuilder("## Files for players\n")
    val usedStores = sortedSetOf<String>()
    objects(readPlan(options)["releases"]).filter { objects(it["distributions"]).isNotEmpty() }.forEach { release ->
        val version = release["version"].toString()
        val directory = release["directory"].toString()
        val folder = target.resolve(release["id"].toString()).apply { mkdirs() }
        val root = File(options.required("root")).resolve(directory)
        val product = parseJson(root.resolve("stores.json").readText()) as Map<*, *>
        listOf("name", "platform").forEach { check(!product[it]?.toString().isNullOrBlank()) { "$directory/stores.json does not give the $it of the product" } }
        val loaders = product["loaders"] as Map<*, *>
        val stores = (product["stores"] as Map<*, *>).keys.map { it.toString() }
        check(knownStores.containsAll(stores)) { "$directory/stores.json names stores this script does not know: ${stores - knownStores}" }
        usedStores += stores
        val tested = mutableListOf<Pair<String, List<TestedMod>>>()
        val files = objects(release["distributions"]).map { distribution ->
            val name = distribution["target"].toString()
            check(distribution["platform"] == "minecraft") { "$name is on a platform this script does not know: ${distribution["platform"]}" }
            val attributes = distribution["attributes"] as Map<*, *>
            val loader = attributes["loader"].toString()
            val game = attributes["minecraft-version"].toString().removePrefix("v")
            check(loader in loaders) { "$directory/stores.json does not describe the loader $loader" }
            val (first, second) = listOf("first", "second").map { copy ->
                val jars = File(options.required(copy)).resolve("$name/players").listFiles().orEmpty()
                check(jars.size == 1 && jars.single().name.endsWith("-$version.jar")) { "The $copy build of $name should hold one JAR of $version: ${jars.map { it.name }}" }
                jars.single()
            }
            val jar = first.readBytes()
            check(first.name == second.name && jar.contentEquals(second.readBytes())) { "The two builds of $name differ" }
            val entries = jarEntries(jar)
            val full = "$version+$game-$loader"
            check(modVersion(entries, loader) == full) { "${first.name} says its version is ${modVersion(entries, loader)}, expected $full" }
            check(!folder.resolve(first.name).exists()) { "Two targets build ${first.name}" }
            folder.resolve(first.name).writeBytes(jar)
            val bundled = entries.keys.filter { it.endsWith(".jar") }.map { it.substringAfterLast('/').removeSuffix(".jar") }.sorted()
            summary.append("\n### ${first.name}\n\n- SHA-256: `${sha256(jar)}`\n- Contains: ${bundled.joinToString { "`$it`" }}\n")
            val description = loaders[loader] as Map<*, *>
            val catalog = File(options.required("root")).resolve("gradle/platform/minecraft/v$game/versions.toml")
            tested += "$game ${description["name"]}" to (description["tested"]?.let { testedMods(objects(it), catalog.readText(), game) } ?: emptyList())
            mapOf("name" to first.name, "version" to full, "minecraft" to game, "loader" to loader)
        }
        val notes = releaseNotes(root.resolve("CHANGELOG.md").readText(), version, directory) { image -> "https://github.com/$repository/${if (image) "raw" else "blob"}/$commit" }
        val page = withTestedMods(notes, tested.flatMap { it.second }) { heading -> testedTable(heading, tested) }
        folder.resolve(notesName).writeText(page)
        files.zip(tested) { file, (_, mods) ->
            folder.resolve(fileNotesName(file.getValue("name"))).writeText(withTestedMods(notes, mods) { mods.joinToString("\n") { "- ${it.name} ${it.version}" } })
        }
        folder.resolve(releaseName).writeText(
            toJson(mapOf("version" to version, "tag" to release["tag"], "channel" to channel(version), "files" to files, "product" to product)) + "\n",
        )
        summary.append("\n## Release notes of ${release["tag"]} on GitHub\n\n$page")
        files.forEach { file -> summary.append("\n## Release notes of ${file["name"]} in the stores\n\n${folder.resolve(fileNotesName(file.getValue("name"))).readText()}") }
    }
    check(target.isDirectory) { "The plan has no files for players" }
    val list = readFolder(target).toSortedMap().entries.joinToString("") { (path, bytes) -> "${sha256(bytes)}  $path\n" }.encodeToByteArray()
    target.resolve(listName).writeBytes(list)
    appendTo("GITHUB_STEP_SUMMARY", summary.toString())
    appendTo("GITHUB_OUTPUT", "digest=${sha256(list)}")
    appendTo("GITHUB_OUTPUT", "stores=${usedStores.joinToString(",")}")
}

/** The release channel the stores know, from the version. */
fun channel(version: String): String = when {
    '-' !in version -> "release"
    "-alpha" in version -> "alpha"
    else -> "beta"
}

/**
 * One approved release for players.
 *
 * @property folder The folder with the files and their release notes.
 * @property content What release.json says.
 */
class PlayerRelease(val folder: File, private val content: Map<*, *>) {
    val tag = content["tag"].toString()
    val channel = content["channel"].toString()
    val notes = folder.resolve(notesName).readText()
    val product = content["product"] as Map<*, *>
    val title = "${product["name"]} ${content["version"]}"

    /** The title of the GitHub Release; it names the platform, because the repository has more than one product. */
    val githubTitle = "$title for ${product["platform"]}"
    val files = objects(content["files"]).map { PlayerFile(this, it) }

    /** The product's project on a store, or null when it does not use the store. */
    fun projectOn(store: String): Any? = ((product["stores"] as Map<*, *>)[store] as Map<*, *>?)?.get("project")
}

/** One file of a release, for one loader and one Minecraft version. */
class PlayerFile(val release: PlayerRelease, content: Map<*, *>) {
    val name = content["name"].toString()
    val version = content["version"].toString()
    val minecraft = content["minecraft"].toString()
    val loader = content["loader"].toString()
    val bytes = release.folder.resolve(name).readBytes()
    val notes = release.folder.resolve(fileNotesName(name)).readText()
    private val description = (release.product["loaders"] as Map<*, *>)[loader] as Map<*, *>
    val loaderName = description["name"].toString()
    val title = "${release.title} ($loaderName $minecraft)"
    val dependencies = objects(description["dependencies"])
}

/** Reads the approved files; fails when anything is not what stage wrote. */
fun approvedReleases(options: Map<String, String>): List<PlayerRelease> {
    val folder = File(options.required("files"))
    val list = folder.resolve(listName).readBytes()
    val expected = options.required("digest")
    check(sha256(list) == expected) { "The list of files is not the approved one: its SHA-256 is ${sha256(list)}, expected $expected" }
    val approved = parseManifest(list)
    val actual = (readFolder(folder) - listName).mapValues { sha256(it.value) }
    val different = (approved.keys + actual.keys).filter { approved[it] != actual[it] }.sorted()
    check(different.isEmpty()) { "The files are not the approved ones: $different" }
    return approved.keys.filter { it.endsWith("/$releaseName") }.sorted().map { path ->
        PlayerRelease(folder.resolve(path).parentFile, parseJson(folder.resolve(path).readText()) as Map<*, *>)
    }
}

/** Puts what was published into the log and the summary. */
fun report(text: String) {
    println(text)
    if (!System.getenv("GITHUB_STEP_SUMMARY").isNullOrEmpty()) appendTo("GITHUB_STEP_SUMMARY", "- $text")
}

/** Whether a release becomes the one GitHub calls the latest: not when a newer version of the same line is published. */
fun isLatest(release: PlayerRelease, releases: List<Map<*, *>>): Boolean {
    fun numbers(tag: String) = tag.substringAfter("/v").split('.').map(String::toInt)
    val line = "${release.tag.substringBefore('/')}/v"
    val newest = releases.filter { it["draft"] == false && it["prerelease"] == false }.map { it["tag_name"].toString() }
        .filter { Regex("${Regex.escape(line)}\\d+\\.\\d+\\.\\d+").matches(it) }
        .maxWithOrNull(compareBy({ numbers(it)[0] }, { numbers(it)[1] }, { numbers(it)[2] }))
    if (release.channel != "release") return false
    return newest == null || numbers(newest).zip(numbers(release.tag)).firstOrNull { (other, own) -> other != own }?.let { (other, own) -> own > other } ?: true
}

fun publishToGitHub(options: Map<String, String>) = approvedReleases(options).forEach { release ->
    val texts = mapOf("name" to release.githubTitle, "body" to release.notes, "prerelease" to (release.channel != "release"))
    val releases = generateSequence(1) { it + 1 }.map { objects(github(options, "releases?per_page=100&page=$it")) }.takeWhile { it.isNotEmpty() }.flatten().toList()
    val existing = releases.firstOrNull { it["tag_name"] == release.tag }
    // Players see nothing until every file is there: the release stays a draft until the last step.
    val draft = existing ?: github(options, "releases", "POST", texts + mapOf("tag_name" to release.tag, "draft" to true)) as Map<*, *>
    val published = draft["draft"] == false
    val assets = objects(draft["assets"]).associateBy { it["name"].toString() }
    check((assets.keys - release.files.map { it.name }.toSet()).isEmpty()) { "The GitHub Release ${release.tag} has other files: ${assets.keys}" }
    release.files.forEach { file ->
        val asset = assets[file.name]
        if (asset != null && asset["state"] == "uploaded" && asset["digest"] == "sha256:${sha256(file.bytes)}") return@forEach
        check(!published) { "The published GitHub Release ${release.tag} does not hold the approved ${file.name}" }
        if (asset != null) github(options, "releases/assets/${asset["id"]}", "DELETE")
        val address = "${draft["upload_url"].toString().substringBefore('{')}?name=${URLEncoder.encode(file.name, Charsets.UTF_8)}"
        val upload = requestTo(address).header("Authorization", "Bearer ${secret("GITHUB_TOKEN")}").header("Content-Type", "application/java-archive")
        val answer = githubAnswer(send(upload.POST(HttpRequest.BodyPublishers.ofByteArray(file.bytes)).build())) as Map<*, *>
        check(answer["state"] == "uploaded") { "GitHub did not store ${file.name}: ${answer["state"]}" }
    }
    val result = if (published) {
        draft
    } else {
        github(options, "releases/${draft["id"]}", "PATCH", texts + mapOf("draft" to false, "make_latest" to isLatest(release, releases).toString())) as Map<*, *>
    }
    report("GitHub: [${release.githubTitle}](${result["html_url"]})")
}

fun publishToModrinth(options: Map<String, String>) = approvedReleases(options).forEach { release ->
    val project = release.projectOn("modrinth")?.toString() ?: return@forEach
    val api = options["api"] ?: "https://api.modrinth.com/v2"
    val token = secret("MODRINTH_TOKEN")
    val list = send(requestTo("$api/project/$project/version").header("Authorization", token).build())
    check(list.statusCode() == 200) { "Modrinth answered ${list.statusCode()} to the list of versions: ${list.body()}" }
    val existing = objects(parseJson(list.body()))
    release.files.forEach { file ->
        val versions = existing.filter { it["version_number"] == file.version }
        if (versions.isNotEmpty()) {
            val hash = MessageDigest.getInstance("SHA-512").digest(file.bytes).joinToString("") { "%02x".format(it) }
            val hashes = versions.flatMap { objects(it["files"]) }.map { (it["hashes"] as Map<*, *>)["sha512"] }
            check(hashes == listOf(hash)) { "The version ${file.version} on Modrinth does not hold the approved ${file.name}" }
            val listing = versions.single()
            check(listing["game_versions"] == listOf(file.minecraft) && listing["loaders"] == listOf(file.loader) && listing["version_type"] == release.channel) {
                "The version ${file.version} on Modrinth is listed as ${listing["version_type"]} for ${listing["game_versions"]} and ${listing["loaders"]}"
            }
            return@forEach report("Modrinth: ${file.version} exists")
        }
        val data = mapOf(
            "project_id" to project,
            "name" to file.title,
            "version_number" to file.version,
            "changelog" to file.notes,
            "game_versions" to listOf(file.minecraft),
            "loaders" to listOf(file.loader),
            "version_type" to release.channel,
            "dependencies" to file.dependencies.map { mapOf("project_id" to it["modrinth"], "dependency_type" to if (it["required"] == true) "required" else "optional") },
            "featured" to false,
            "status" to "listed",
            "file_parts" to listOf("file"),
            "primary_file" to "file",
        )
        val answer = send(requestTo("$api/version").header("Authorization", token).postForm(formOf("data", data, file)).build())
        check(answer.statusCode() == 200) { "Modrinth answered ${answer.statusCode()} to ${file.name}: ${answer.body()}" }
        report("Modrinth: ${file.version} is ${(parseJson(answer.body()) as Map<*, *>)["id"]}")
    }
}

/** What to do when nobody can say whether CurseForge has a file. The record then stays as `running`, so a repeated job stops here. */
val curseForgeRecovery = "Delete the files of this version from the project on CurseForge and the artifacts curseforge-* from this run, then repeat this job"

/** Which files are on CurseForge, by name. `running` stays true when an upload stopped without saying how it ended. */
fun writeRecord(record: File, running: Boolean, files: Map<String, Any?>) {
    record.absoluteFile.parentFile.mkdirs()
    record.writeText(toJson(mapOf("running" to running, "files" to files)) + "\n")
}

/** The files a record names. */
fun recordedFiles(record: File): Map<String, Any?> = ((parseJson(record.readText()) as Map<*, *>)["files"] as Map<*, *>).entries.associate { it.key.toString() to it.value }

fun beginCurseForge(options: Map<String, String>) {
    val record = File(options.required("record"))
    check(!record.isFile || (parseJson(record.readText()) as Map<*, *>)["running"] == false) {
        "It is not known which files an earlier upload to CurseForge left there. $curseForgeRecovery"
    }
    writeRecord(record, running = true, files = if (record.isFile) recordedFiles(record) else emptyMap())
}

fun publishToCurseForge(options: Map<String, String>) {
    val record = File(options.required("record"))
    val uploaded = recordedFiles(record).toMutableMap()
    approvedReleases(options).filter { it.projectOn("curseforge") != null }.flatMap { it.files }.forEach { file ->
        val id = uploaded[file.name] ?: uploadToCurseForge(options, file) { writeRecord(record, running = false, files = uploaded) }
        uploaded[file.name] = id
        writeRecord(record, running = true, files = uploaded)
        report("CurseForge: ${file.name} is $id")
    }
    writeRecord(record, running = false, files = uploaded)
}

/** Uploads one file and returns the ID CurseForge gives it. Calls [refused] when CurseForge certainly did not take the file. */
fun uploadToCurseForge(options: Map<String, String>, file: PlayerFile, refused: () -> Unit): Any {
    val project = file.release.projectOn("curseforge")
    val metadata = mapOf(
        "changelog" to file.notes,
        "changelogType" to "markdown",
        "displayName" to file.title,
        "gameVersionNames" to listOf(file.minecraft, file.loaderName, "Client", "Server"),
        "releaseType" to file.release.channel,
        "relations" to mapOf(
            "projects" to file.dependencies.map { mapOf("slug" to it["curseforge"], "type" to if (it["required"] == true) "requiredDependency" else "optionalDependency") },
        ),
    )
    val address = "${options["api"] ?: "https://minecraft.curseforge.com"}/api/projects/$project/upload-file"
    val answer = try {
        send(requestTo(address).header("X-Api-Token", secret("CURSEFORGE_TOKEN")).postForm(formOf("metadata", metadata, file)).build())
    } catch (failure: IOException) {
        throw IllegalStateException("The result of uploading ${file.name} is unknown: $failure. $curseForgeRecovery", failure)
    }
    if (answer.statusCode() in 400..499) {
        refused()
        error("CurseForge refused ${file.name} with ${answer.statusCode()}: ${answer.body()}")
    }
    val id = if (answer.statusCode() == 200) (runCatching { parseJson(answer.body()) }.getOrNull() as? Map<*, *>)?.get("id") else null
    return checkNotNull(id) { "CurseForge answered ${answer.statusCode()} to ${file.name}: ${answer.body()}. $curseForgeRecovery" }
}

/** The form Modrinth and CurseForge take: the description as JSON, then the file. */
fun formOf(field: String, description: Map<String, Any?>, file: PlayerFile): List<FormPart> = listOf(
    FormPart(name = field, content = toJson(description).encodeToByteArray(), type = "application/json"),
    FormPart(name = "file", content = file.bytes, type = "application/java-archive", file = file.name),
)

runCommand(
    args,
    mapOf(
        "stage" to ::stage,
        "github" to ::publishToGitHub,
        "modrinth" to ::publishToModrinth,
        "begin-curseforge" to ::beginCurseForge,
        "curseforge" to ::publishToCurseForge,
    ),
)

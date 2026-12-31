#!/usr/bin/env kotlinr
@file:Import("../../json-support.main.kts", "../../release-support.main.kts", "../../player-release-support.main.kts")

// Publishes the files for Minecraft players to the stores their product names: Modrinth and CurseForge. Takes the folder
// and the digest that player-release.main.kts stage writes.
//
// Usage: kotlinr store-release.main.kts <command> --name value ...
//
// modrinth    Creates one version for each file of a product that names Modrinth.
//             --files <folder> --digest <SHA-256>; MODRINTH_TOKEN
// begin-curseforge
//             Writes down that an upload to CurseForge begins; fails when an earlier one never ended. CurseForge offers no
//             way to ask which files exist, so the record names those uploaded. Save it before the upload and after it.
//             --record <file>
// curseforge  Uploads each file of a product that names CurseForge, unless the record names the file.
//             --files <folder> --digest <SHA-256> --record <file>; CURSEFORGE_TOKEN
//
// modrinth and curseforge can be repeated after a failure: what is already published is checked and left alone. For tests,
// --api replaces the server's address.

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** The product's project on a store, or null when it does not use the store. */
fun projectOn(release: PlayerRelease, store: String): Any? = ((release.product["stores"] as Map<*, *>)[store] as Map<*, *>?)?.get("project")

/** One file of a release, for one loader and one Minecraft version. */
class ModFile(file: PlayerFile) {
    val release = file.release
    val name = file.name
    val bytes = file.bytes
    val notes = file.notes
    val version = file.content["version"].toString()
    val minecraft = file.content["minecraft"].toString()
    val loader = file.content["loader"].toString()
    private val description = (release.product["loaders"] as Map<*, *>)[loader] as Map<*, *>
    val loaderName = description["name"].toString()
    val title = "${release.title} ($loaderName $minecraft)"
    val dependencies = objects(description["dependencies"])
}

fun modFiles(release: PlayerRelease): List<ModFile> = release.files.map(::ModFile)

fun publishToModrinth(options: Map<String, String>) = approvedReleases(options).forEach { release ->
    val project = projectOn(release, "modrinth")?.toString() ?: return@forEach
    val api = options["api"] ?: "https://api.modrinth.com/v2"
    val token = secret("MODRINTH_TOKEN")
    val list = send(requestTo("$api/project/$project/version").header("Authorization", token).build())
    check(list.statusCode() == 200) { "Modrinth answered ${list.statusCode()} to the list of versions: ${list.body()}" }
    val existing = objects(parseJson(list.body()))
    modFiles(release).forEach { file ->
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
    approvedReleases(options).filter { projectOn(it, "curseforge") != null }.flatMap(::modFiles).forEach { file ->
        val id = uploaded[file.name] ?: uploadToCurseForge(options, file) { writeRecord(record, running = false, files = uploaded) }
        uploaded[file.name] = id
        writeRecord(record, running = true, files = uploaded)
        report("CurseForge: ${file.name} is $id")
    }
    writeRecord(record, running = false, files = uploaded)
}

/** Uploads one file and returns the ID CurseForge gives it. Calls [refused] when CurseForge certainly did not take the file. */
fun uploadToCurseForge(options: Map<String, String>, file: ModFile, refused: () -> Unit): Any {
    val project = projectOn(file.release, "curseforge")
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
fun formOf(field: String, description: Map<String, Any?>, file: ModFile): List<FormPart> = listOf(
    FormPart(name = field, content = toJson(description).encodeToByteArray(), type = "application/json"),
    FormPart(name = "file", content = file.bytes, type = "application/java-archive", file = file.name),
)

runCommand(
    args,
    mapOf(
        "modrinth" to ::publishToModrinth,
        "begin-curseforge" to ::beginCurseForge,
        "curseforge" to ::publishToCurseForge,
    ),
)

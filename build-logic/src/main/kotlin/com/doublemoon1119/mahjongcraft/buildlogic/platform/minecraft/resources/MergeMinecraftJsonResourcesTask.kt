package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.resources

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.zip.ZipFile

/**
 * 把多個資源資料夾中同路徑的 Minecraft JSON 資源合併成一份，例如各模組各自的語系檔。
 *
 * - 合併的檔案是 [isMergedMinecraftJsonResource] 列出的路徑：語系檔與聲音清單。
 * - 同一路徑的檔案以第一層 key 合併；兩個檔案有相同的 key 時任務失敗，不讓後者靜默覆蓋前者。
 * - 只有一個來源的路徑原樣輸出，讓打包時這些路徑一律取自這個任務。
 */
@CacheableTask
abstract class MergeMinecraftJsonResourcesTask : DefaultTask() {
    /** 要合併的資源根目錄，例如 `src/jvmMain/resources`。不存在的目錄略過。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resourceDirectories: ConfigurableFileCollection

    /** 合併結果的資源根目錄。 */
    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    /** 依相對路徑分組並合併。 */
    @TaskAction
    fun merge() {
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        val sources = resourceDirectories.files.filter(File::isDirectory).flatMap { root ->
            root.walkTopDown().filter(File::isFile).mapNotNull { file ->
                val path = file.relativeTo(root).invariantSeparatorsPath
                if (isMergedMinecraftJsonResource(path)) path to file else null
            }.toList()
        }
        sources.groupBy(keySelector = { it.first }, valueTransform = { it.second }).toSortedMap().forEach { (path, files) ->
            val target = output.resolve(path)
            target.parentFile.mkdirs()
            target.writeText(JSON.encodeToString(JsonObject.serializer(), mergeJsonObjects(path, files)) + "\n")
        }
    }

    private companion object {
        /** 輸出格式：每個條目一行，方便比對。 */
        val JSON: Json = Json { prettyPrint = true }
    }
}

/**
 * 判斷資源路徑是否需要跨模組合併：`assets/<namespace>/lang/<language>.json` 與 `assets/<namespace>/sounds.json`。
 *
 * @param path 相對於資源根目錄、以 `/` 分隔的路徑。
 * @return 需要合併時為 true。
 */
internal fun isMergedMinecraftJsonResource(path: String): Boolean {
    val parts = path.split('/')
    if (parts.firstOrNull() != "assets" || !path.endsWith(".json")) return false
    return (parts.size == 4 && parts[2] == "lang") || (parts.size == 3 && parts[2] == "sounds.json")
}

/** 打包時取自合併結果、不直接從各資源資料夾複製的路徑樣式。 */
internal val MERGED_MINECRAFT_JSON_RESOURCE_PATTERNS: List<String> = listOf("assets/*/lang/*.json", "assets/*/sounds.json")

/**
 * 以第一層 key 合併同一路徑的 JSON 物件。
 *
 * @param path 這些檔案共同的相對路徑，用於錯誤訊息。
 * @param files 要合併的檔案，依資源目錄的順序排列。
 * @return 合併後的物件，依 key 排序。
 * @throws GradleException 檔案不是 JSON 物件，或兩個檔案有相同的 key 時拋出。
 */
internal fun mergeJsonObjects(path: String, files: List<File>): JsonObject {
    val owners = sortedMapOf<String, File>()
    val merged = sortedMapOf<String, JsonElement>()
    files.forEach { file ->
        val content = try {
            Json.parseToJsonElement(file.readText()).jsonObject
        } catch (exception: IllegalArgumentException) {
            throw GradleException("$file is not a JSON object", exception)
        }
        content.forEach { (key, value) ->
            val owner = owners.putIfAbsent(key, file)
            if (owner != null) {
                throw GradleException("Duplicate key \"$key\" in $path: defined in both $owner and $file")
            }
            merged[key] = value
        }
    }
    return JsonObject(merged)
}

/**
 * 驗證打包好的 mod JAR 中，合併的語系檔與聲音清單含有每個來源模組的全部 key。
 *
 * 確認打包確實取用合併結果，而不是其中一個模組的檔案。
 */
@CacheableTask
abstract class VerifyPackagedMinecraftJsonResourcesTask : DefaultTask() {
    /** 要檢查的 mod JAR。 */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val modJar: RegularFileProperty

    /** 合併前的資源根目錄，與 [MergeMinecraftJsonResourcesTask.resourceDirectories] 相同。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resourceDirectories: ConfigurableFileCollection

    /** 列出 JAR 中缺少的 key。 */
    @TaskAction
    fun verify() {
        val expected = sortedMapOf<String, MutableSet<String>>()
        resourceDirectories.files.filter(File::isDirectory).forEach { root ->
            root.walkTopDown().filter(File::isFile).forEach { file ->
                val path = file.relativeTo(root).invariantSeparatorsPath
                if (isMergedMinecraftJsonResource(path)) {
                    expected.getOrPut(path, ::mutableSetOf) += Json.parseToJsonElement(file.readText()).jsonObject.keys
                }
            }
        }
        val missing = ZipFile(modJar.get().asFile).use { jar ->
            expected.flatMap { (path, keys) ->
                val entry = jar.getEntry(path) ?: return@flatMap listOf("$path is missing")
                val packaged = jar.getInputStream(entry).use { Json.parseToJsonElement(it.reader().readText()).jsonObject.keys }
                (keys - packaged).map { "$path is missing $it" }
            }
        }
        if (missing.isNotEmpty()) {
            throw GradleException("Packaged Minecraft resources are incomplete:\n" + missing.joinToString("\n") { "  - $it" })
        }
    }
}

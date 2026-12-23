pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

/** 主專案這次要發布的內容。只在檢查即將上傳的檔案時有值，其餘的函式庫這時從 Maven Central 取得已經發布的版本。 */
val bundlePublications: List<String> = providers.gradleProperty("mahjongcraft.bundlePublications").orNull.orEmpty().split(",").filter { it.isNotEmpty() }

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
    repositories {
        // 專案自己的函式庫只從這次發布的位置取得，不使用網路上或本機快取的其他版本。
        exclusiveContent {
            forRepository { maven(rootDir.resolve(providers.gradleProperty("mahjongcraft.libraryRepository").get())) }
            filter {
                if (bundlePublications.isEmpty()) includeGroup("com.doublemoon1119.mahjongcraft")
                bundlePublications.map { it.split(":") }.forEach { (group, name, version) -> includeVersion(group, name, version) }
            }
        }
        mavenCentral()
    }
}

rootProject.name = "published-library-test"

// 每個子專案只引用一種用途的函式庫，缺少的依賴才不會剛好由別的函式庫帶進來。
include("all")

/** 其他子專案直接使用的函式庫的版本名稱。 */
val usedVersions = mapOf(
    "baseline" to listOf("extension-api-version"),
    "client" to listOf("flow-version"),
    "example" to listOf("extension-api-version"),
    "extension" to listOf("extension-api-version"),
    "maven" to listOf("extension-api-version", "flow-version", "storage-version"),
    "platform" to listOf("extension-api-version", "flow-version"),
    "storage" to listOf("storage-version"),
    "tutorial" to listOf("extension-api-version"),
)

// 檢查即將上傳的檔案時，開發中的版本不在那些檔案中，也不在 Maven Central 上，因此略過使用它們的子專案。all 仍會單獨取得每個要發布的函式庫。
val catalog: String = providers.fileContents(layout.settingsDirectory.file("../gradle/libs.versions.toml")).asText.get()
usedVersions.forEach { (project, versions) ->
    // 沒有必須相容的上一個版本時，主專案不提供它的擴充。
    if (project == "baseline" && !providers.gradleProperty("mahjongcraft.baselineVersion").isPresent) return@forEach
    val inDevelopment = versions.filter { Regex("^${Regex.escape(it)} = \".*-SNAPSHOT\"", RegexOption.MULTILINE).containsMatchIn(catalog) }
    if (bundlePublications.isEmpty() || inDevelopment.isEmpty()) include(project) else logger.lifecycle("Skipping $project: $inDevelopment in development")
}

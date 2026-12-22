package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import com.doublemoon1119.mahjongcraft.buildlogic.verification.ChangelogSection
import com.doublemoon1119.mahjongcraft.buildlogic.verification.UNRELEASED_HEADING
import com.doublemoon1119.mahjongcraft.buildlogic.verification.changelogSections

/** 列出不相容改動的小節的英文標題。 */
private const val BREAKING_CHANGES: String = "Breaking changes"

/** klib 簽章檔的副檔名；同一個模組的 JVM 簽章檔沒有 `.klib`。 */
private const val KLIB_DUMP_SUFFIX: String = ".klib.api"

/** JVM 與 klib 簽章檔共同的副檔名。 */
private const val DUMP_SUFFIX: String = ".api"

/**
 * 一條版本線要檢查的內容。
 *
 * @property id 版本線 ID，例如 `logic`。
 * @property version 目前的版本。
 * @property changelogPath 更新說明相對於 repository 根目錄的路徑。
 * @property changelog 更新說明的內容。
 * @property dumps 目前的簽章檔內容，key 為相對於 repository 根目錄的路徑。
 */
internal class VersionLine(
    val id: String,
    val version: ReleaseVersion,
    val changelogPath: String,
    val changelog: String,
    val dumps: Map<String, String>,
) {
    /** 更新說明的版本段落。 */
    val sections: List<ChangelogSection> = changelogSections(changelog)

    /** 更新說明記載的已發布版本。 */
    val releasedVersions: List<ReleaseVersion> = sections.mapNotNull { it.version }.map(::ReleaseVersion)

    /** 目前的版本必須相容的上一個版本；沒有時為 null。 */
    val baseline: ReleaseVersion? = compatibleBaseline(version, releasedVersions)

    /** 發布 [version] 時的 Git tag 名稱。 */
    fun tagOf(version: ReleaseVersion): String = "$id/v$version"
}

/**
 * 檢查版本號碼與更新說明是否一致。
 *
 * - 已發布的版本是更新說明中最新的版本，有自己的內容，而且沒有尚未發布的改動。
 * - 開發中的版本比每個已發布的版本新，改動寫在 `Unreleased`。
 * - 每個有 Git tag 的版本都在更新說明中；少了它，相容性就會和錯誤的版本比較，或完全不比較。
 * - 必須與上一個版本相容時，更新說明不能列出不相容的改動。
 *
 * @param line 要檢查的版本線。
 * @param taggedVersions 有 Git tag 的版本。
 * @return 找到的問題；沒有問題時為空。
 */
internal fun versionProblems(line: VersionLine, taggedVersions: List<ReleaseVersion>): List<String> = buildList {
    val version = line.version
    val described = line.releasedVersions.map { it.text }.toSet()
    taggedVersions.filter { it.text !in described }.sorted().forEach { add("${line.changelogPath} has no dated section for the released $it") }
    val newest = line.releasedVersions.maxOrNull()
    val unreleased = line.sections.firstOrNull { it.heading == UNRELEASED_HEADING }
    val own = if (version.inDevelopment) unreleased else line.sections.firstOrNull { it.version == version.text }
    when {
        version.inDevelopment -> {
            if (newest != null && version <= newest) add("version $version must be newer than the released $newest")
            if (unreleased == null) add("${line.changelogPath} needs a section \"$UNRELEASED_HEADING\" while the version is $version")
        }
        own == null -> add("${line.changelogPath} has no dated section for $version")
        else -> {
            if (version != newest && newest != null && version < newest) add("version $version is older than the released $newest")
            if (own.subsections.all { it.entries == 0 }) add("${line.changelogPath} describes nothing for $version")
            if (unreleased != null && unreleased.subsections.any { it.entries > 0 }) {
                add("${line.changelogPath} lists unreleased changes, but the version is still $version; move it to the next -SNAPSHOT")
            }
        }
    }
    val breaking = own?.subsections?.firstOrNull { it.title == BREAKING_CHANGES }?.entries ?: 0
    if (line.baseline != null && breaking > 0) {
        add("${line.changelogPath} lists breaking changes, but $version promises to be compatible with ${line.baseline}")
    }
}

/**
 * 比對兩個版本的全部簽章檔。
 *
 * @param baseline 上一個版本的簽章檔內容，key 為路徑。
 * @param current 目前的簽章檔內容，key 為路徑。
 * @param sealedTypes 取得一個簽章檔的模組目前的 sealed 型別，見 [sealedTypes]。
 * @return 不相容的改動，格式為 `<路徑>: <改動>`。
 */
internal fun apiProblems(
    baseline: Map<String, String>,
    current: Map<String, String>,
    sealedTypes: (path: String) -> Set<String>,
): List<String> = baseline.toSortedMap().flatMap { (path, old) ->
    val new = current[path]
    val problems = when {
        new == null -> listOf("removed the whole file")
        path.endsWith(KLIB_DUMP_SUFFIX) -> klibApiProblems(old, new)
        // 有 klib 簽章檔的模組由它檢查新增的內容，它看得出型別是否為 sealed。
        path.removeSuffix(DUMP_SUFFIX) + KLIB_DUMP_SUFFIX in current -> jvmApiProblems(old, new, sealedTypes = null)
        else -> jvmApiProblems(old, new, sealedTypes = sealedTypes(path))
    }
    problems.map { "$path: $it" }
}

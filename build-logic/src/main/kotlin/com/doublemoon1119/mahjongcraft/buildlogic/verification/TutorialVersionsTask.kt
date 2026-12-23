package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.Internal
import org.gradle.work.DisableCachingByDefault

/** 讀取教學頁面與 version catalog 的共用設定。 */
@DisableCachingByDefault(because = "Reads and writes only a few small files")
abstract class TutorialVersionsTask : DefaultTask() {
    /** Repository 根目錄，用於顯示相對路徑。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 全部教學頁面。 */
    @get:Internal
    abstract val pages: ConfigurableFileCollection

    /** 所有平台共用的 version catalog。 */
    @get:Internal
    abstract val libraryCatalog: RegularFileProperty

    /** 教學使用的 Minecraft 版本的 version catalog。 */
    @get:Internal
    abstract val minecraftCatalog: RegularFileProperty

    /**
     * 讀取 version catalog，取得頁面應有的版本。
     *
     * @return 每個寫著版本的位置。
     */
    internal fun versions(): List<TutorialVersion> = tutorialVersions(
        libraries = catalogVersions(libraryCatalog.get().asFile.readText()),
        minecraft = catalogVersions(minecraftCatalog.get().asFile.readText()),
    )
}

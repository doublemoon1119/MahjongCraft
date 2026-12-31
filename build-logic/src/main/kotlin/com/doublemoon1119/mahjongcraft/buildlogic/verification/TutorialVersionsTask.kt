package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Internal
import org.gradle.work.DisableCachingByDefault

/** 讀取教學頁面的共用設定。 */
@DisableCachingByDefault(because = "Reads and writes only a few small files")
abstract class TutorialVersionsTask : DefaultTask() {
    /** Repository 根目錄，用於顯示相對路徑。 */
    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    /** 全部教學頁面。 */
    @get:Internal
    abstract val pages: ConfigurableFileCollection

    /** 頁面中每個寫著版本的位置與應有的版本。平台的章節由該平台自己的外掛加入。 */
    @get:Internal
    abstract val versions: ListProperty<TutorialVersion>
}

package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/** 把 version catalog 的版本寫進教學頁面。 */
@DisableCachingByDefault(because = "Changes files of the repository")
abstract class UpdateTutorialVersionsTask : TutorialVersionsTask() {
    /** 只改寫版本不同的頁面，並列出改了哪些。 */
    @TaskAction
    fun update() {
        val versions = versions.get()
        pages.files.sorted().forEach { page ->
            val text = page.readText()
            val updated = updateTutorialVersions(text, versions)
            if (updated != text) {
                page.writeText(updated)
                logger.lifecycle("Updated ${page.relativeTo(rootDirectory.get().asFile).invariantSeparatorsPath}")
            }
        }
    }
}

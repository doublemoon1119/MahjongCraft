package com.doublemoon1119.mahjongcraft.buildlogic.verification

import org.gradle.api.GradleException
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/** 確認教學頁面中的版本與 version catalog 相同。 */
@DisableCachingByDefault(because = "Reads only a few small files")
abstract class VerifyTutorialVersionsTask : TutorialVersionsTask() {
    /** 比對每一頁並一次列出全部問題。沒有教學頁面時不檢查。 */
    @TaskAction
    fun verify() {
        val root = rootDirectory.get().asFile
        val texts = pages.files.sorted().associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
        if (texts.isEmpty()) return
        val problems = tutorialVersionProblems(texts, versions.get())
        if (problems.isNotEmpty()) throw GradleException("The versions in the tutorial are out of date:\n${problems.joinToString("\n")}")
    }
}

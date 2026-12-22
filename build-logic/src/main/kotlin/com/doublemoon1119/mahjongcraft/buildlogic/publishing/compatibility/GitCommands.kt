package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import org.gradle.api.GradleException
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 執行 Git 並取得輸出。
 *
 * @param root repository 根目錄。
 * @param arguments Git 的參數。
 * @param failure 失敗時的說明；後面會附上 Git 的訊息。
 * @return 標準輸出。
 * @throws GradleException Git 執行失敗。
 */
internal fun ExecOperations.git(root: File, arguments: List<String>, failure: () -> String): String {
    val output = ByteArrayOutputStream()
    val errors = ByteArrayOutputStream()
    val result = exec {
        workingDir(root)
        commandLine(listOf("git") + arguments)
        standardOutput = output
        errorOutput = errors
        isIgnoreExitValue = true
    }
    if (result.exitValue != 0) throw GradleException("${failure()}. Git said: ${errors.toString(Charsets.UTF_8).trim()}")
    return output.toString(Charsets.UTF_8)
}

/**
 * 找不到已發布版本的 Git tag 時的說明。
 *
 * @param tag Git tag 的名稱。
 * @return 原因與解決方式。
 */
internal fun missingTagMessage(tag: String): String =
    "The Git tag $tag is missing. Fetch it with `git fetch --tags`; if that version is not released yet, finish its release first"

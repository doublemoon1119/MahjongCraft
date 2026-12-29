package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import java.io.File

/** 執行 Git，不受使用者的設定影響。 */
internal fun git(root: File, vararg arguments: String) {
    val command = listOf("git", "-c", "user.name=test", "-c", "user.email=test@example.com", "-c", "core.hooksPath=/dev/null") + arguments
    val process = ProcessBuilder(command).directory(root).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().readText()
    check(process.waitFor() == 0) { "git ${arguments.joinToString(" ")} failed: $output" }
}

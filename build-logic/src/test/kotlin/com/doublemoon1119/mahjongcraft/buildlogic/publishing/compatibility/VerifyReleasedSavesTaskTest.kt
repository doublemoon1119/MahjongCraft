package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import org.gradle.testkit.runner.GradleRunner
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

/** 以有 Git tag 的 repository 驗證已發布版本的存檔範例是否都保留著。 */
class VerifyReleasedSavesTaskTest {
    /** 存檔沒有改變時通過；玩家設定、連線內容與描述改變也不影響。 */
    @Test
    fun `unchanged saves pass`() = withRepository { root ->
        listOf("config.toml", "packet.bin", "state.txt").forEach { root.resolve("$SAMPLES/$it").writeText("new") }

        run(root).build()
    }

    /** 存檔改變或移除後失敗，並說明要保留到哪裡；保留內容不同的檔案仍然失敗，保留原本的內容後通過。 */
    @Test
    fun `a changed or removed save must be kept`() = withRepository { root ->
        root.resolve("$SAMPLES/state.json").writeText("{\"new\":1}")
        root.resolve("$SAMPLES/world.nbt").delete()
        root.resolve("$SAMPLES/三人.json").delete()
        val output = run(root).buildAndFail().output
        assertContains(output, "git show minecraft-mod/v0.4.0:$SAMPLES/state.json > $SAMPLES/v0.4.0/state.json")
        assertContains(output, "$SAMPLES/world.nbt of 0.4.0")
        assertContains(output, "$SAMPLES/三人.json of 0.4.0")

        val frozen = root.resolve("$SAMPLES/v0.4.0").apply { mkdirs() }
        frozen.resolve("world.nbt").writeText("world")
        frozen.resolve("三人.json").writeText(STATE)
        frozen.resolve("state.json").writeText("{\"other\":1}")
        val changed = run(root).buildAndFail().output
        assertContains(changed, "$SAMPLES/state.json of 0.4.0")
        assertFalse("world.nbt" in changed)

        frozen.resolve("state.json").writeText(STATE)
        run(root).build()
    }

    /** 之後的每個正式版本也要保留；預覽版本與已經不能升級的版本不用。 */
    @Test
    fun `every later release is checked`() = withRepository { root ->
        listOf("0.3.0" to "{\"old\":1}", "0.4.1-beta.1" to "{\"beta\":1}", "0.4.1" to "{\"later\":1}").forEach { (version, state) ->
            root.resolve("$SAMPLES/state.json").writeText(state)
            git(root, "add", "--all")
            git(root, "commit", "--quiet", "--no-gpg-sign", "--message", version)
            git(root, "tag", "--no-sign", "minecraft-mod/v$version")
        }
        root.resolve("$SAMPLES/state.json").writeText(STATE)

        val output = run(root).buildAndFail().output
        assertContains(output, "$SAMPLES/state.json of 0.4.1;")
        assertFalse("beta" in output || "0.3.0" in output)
    }

    /** 沒有最舊版本的 Git tag 時說明如何取得，不會略過。 */
    @Test
    fun `a missing tag fails`() = withRepository { root ->
        git(root, "tag", "-d", "minecraft-mod/v0.4.0")

        assertContains(run(root).buildAndFail().output, "The Git tag minecraft-mod/v0.4.0 is missing. Fetch it with `git fetch --tags`")
    }

    /** 建立已經發布 0.4.0 的 repository。 */
    private fun withRepository(block: (File) -> Unit) {
        val root = createTempDirectory("mahjongcraft-released-saves-test").toFile()
        try {
            root.resolve(SAMPLES).mkdirs()
            root.resolve("$SAMPLES/state.json").writeText(STATE)
            root.resolve("$SAMPLES/三人.json").writeText(STATE)
            root.resolve("$SAMPLES/world.nbt").writeText("world")
            listOf("config.toml", "packet.bin", "state.txt").forEach { root.resolve("$SAMPLES/$it").writeText("old") }
            root.resolve("settings.gradle").writeText("")
            root.resolve("build.gradle").writeText(
                """
                plugins { id("mahjongcraft.target-management") }
                com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.VerifyReleasedSavesTaskKt.registerReleasedSavesCheck(project)
                """.trimIndent() + "\n",
            )
            root.resolve(".gitignore").writeText(".gradle/\nbuild/\n")
            git(root, "init", "--quiet")
            git(root, "add", "--all")
            git(root, "commit", "--quiet", "--no-gpg-sign", "--message", "release")
            git(root, "tag", "--no-sign", "minecraft-mod/v0.4.0")
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    /** 執行存檔檢查。 */
    private fun run(root: File): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        .withArguments("verifyReleasedSaves", "--configuration-cache")

    private companion object {
        /** 測試的範例資料夾。 */
        const val SAMPLES = "flow/format/samples"

        /** 0.4.0 寫出的對局存檔。 */
        const val STATE = "{\"a\":1}"
    }
}

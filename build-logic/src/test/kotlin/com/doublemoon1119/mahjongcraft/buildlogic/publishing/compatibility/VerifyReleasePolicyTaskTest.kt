package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import org.gradle.testkit.runner.GradleRunner
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** 以有 Git tag 的 repository 驗證版本、更新說明與 API 相容性的檢查。 */
class VerifyReleasePolicyTaskTest {
    /** 第一次發布沒有基準；之後相容的新增通過。 */
    @Test
    fun `a first release and a compatible addition pass`() = withRepository { root ->
        run(root).build()

        startNextVersion(root)
        root.resolve(DUMP).writeText(API.replace("}", "\tpublic fun name ()Ljava/lang/String;\n}"))
        val result = run(root).build()

        assertContains(result.output, "logic 1.0.1-SNAPSHOT: comparing the API with logic/v1.0.0")
    }

    /** 不相容的改動失敗；列在清單中、附上原因後通過；改動消失後清單的項目失敗。提高承諾範圍的版本不比對。 */
    @Test
    fun `an incompatible change needs an accepted entry or a higher version`() = withRepository { root ->
        startNextVersion(root)
        root.resolve(DUMP).writeText(API.replace("size", "length"))
        assertContains(run(root).buildAndFail().output, "incompatible API change: $CHANGE")

        val accepted = root.resolve("config/api-compatibility/accepted.txt").apply { parentFile.mkdirs() }
        accepted.writeText("# Nobody can call it.\n$CHANGE\n")
        run(root).build()

        root.resolve(DUMP).writeText(API)
        assertContains(run(root).buildAndFail().output, "accepts a change that no longer exists: $CHANGE")

        accepted.delete()
        root.resolve(DUMP).writeText(API.replace("size", "length"))
        setVersion(root, "2.0.0-SNAPSHOT")
        run(root).build()
    }

    /** 相容的基準沒有 Git tag 時說明如何取得，不會略過。 */
    @Test
    fun `a missing tag fails`() = withRepository { root ->
        startNextVersion(root)
        git(root, "tag", "-d", "logic/v1.0.0")

        assertContains(run(root).buildAndFail().output, "The Git tag logic/v1.0.0 is missing. Fetch it with `git fetch --tags`")
    }

    /** 沒有簽章檔的版本線從未有過 Git tag 時沒有要比對的 API；有過 tag 時，移除簽章檔仍然失敗。 */
    @Test
    fun `a line without an API needs no tag`() = withRepository { root ->
        startNextVersion(root)
        root.resolve(DUMP).delete()
        assertContains(run(root).buildAndFail().output, "incompatible API change: $DUMP: removed the whole file")

        git(root, "tag", "-d", "logic/v1.0.0")
        run(root).build()
    }

    /** 不再發布的版本線沒有簽章檔，之後的版本也沒有 Git tag：最新的 tag 也沒有簽章檔時通過，還有簽章檔時失敗。 */
    @Test
    fun `a line that stopped publishing needs no tag for later versions`() = withRepository { root ->
        setVersion(root, "1.0.2-SNAPSHOT")
        root.resolve(DUMP).delete()
        val changelog = root.resolve("mahjong-logic/CHANGELOG.md")
        changelog.writeText(changelog.readText().replace("## 1.0.0", "## 1.0.1 - 2027-02-01\n\n### Breaking changes\n\n### Fixed\n\n- A fix.\n\n## 1.0.0"))
        assertContains(run(root).buildAndFail().output, "The Git tag logic/v1.0.1 is missing")

        git(root, "add", "--all")
        git(root, "commit", "--quiet", "--no-gpg-sign", "--message", "release without an API")
        git(root, "tag", "--force", "--no-sign", "logic/v1.0.0")
        run(root).build()
    }

    /** 更新說明少了已經發布的版本時失敗，不會因此略過相容性檢查。 */
    @Test
    fun `a changelog without a released version fails`() = withRepository { root ->
        startNextVersion(root)
        root.resolve("mahjong-logic/CHANGELOG.md").writeText("# Changelog\n\n## Unreleased\n\n### Breaking changes\n")

        assertContains(run(root).buildAndFail().output, "logic: mahjong-logic/CHANGELOG.md has no dated section for the released 1.0.0")
    }

    /** 版本與更新說明不一致時，一次列出各自的原因。 */
    @Test
    fun `versions and changelogs must agree`() {
        fun problems(version: String, changelog: String) =
            versionProblems(VersionLine("logic", ReleaseVersion(version), "CHANGELOG.md", changelog, emptyMap()), taggedVersions = emptyList())

        val released = changelog(unreleased = "", released = "- First release.")
        assertEquals(emptyList(), problems("1.0.0", released))
        assertEquals(emptyList(), problems("1.0.1-SNAPSHOT", released))
        assertEquals(listOf("CHANGELOG.md has no dated section for 1.0.1"), problems("1.0.1", released))
        assertEquals(listOf("version 1.0.0-SNAPSHOT must be newer than the released 1.0.0"), problems("1.0.0-SNAPSHOT", released))
        assertEquals(listOf("CHANGELOG.md describes nothing for 1.0.0"), problems("1.0.0", changelog(unreleased = "", released = "")))
        assertEquals(
            listOf("CHANGELOG.md lists unreleased changes, but the version is still 1.0.0; move it to the next -SNAPSHOT"),
            problems("1.0.0", changelog(unreleased = "- A change.", released = "- First release.")),
        )
        val breaking = released.replaceFirst("### Breaking changes\n", "### Breaking changes\n\n- Everything.\n")
        assertEquals(listOf("CHANGELOG.md lists breaking changes, but 1.0.1-SNAPSHOT promises to be compatible with 1.0.0"), problems("1.0.1-SNAPSHOT", breaking))
        assertFalse(problems("2.0.0-SNAPSHOT", breaking).any())
    }

    /** 建立已經發布 1.0.0 的 repository。 */
    private fun withRepository(block: (File) -> Unit) {
        val root = createTempDirectory("mahjongcraft-release-policy-test").toFile()
        try {
            val others = listOf("ai", "flow", "format", "extension-api", "rules", "storage").joinToString("\n") { "$it-version = \"1.0.0-SNAPSHOT\"" }
            root.resolve("gradle").mkdirs()
            root.resolve("gradle/libs.versions.toml").writeText("[versions]\nlogic-version = \"1.0.0\"\n$others\n")
            listOf("logic", "ai", "flow", "format", "extension", "rules", "storage").forEach { line ->
                val folder = root.resolve("mahjong-$line").apply { mkdirs() }
                val text = if (line == "logic") changelog(unreleased = "", released = "- First release.") else "# Changelog\n\n## Unreleased\n\n### Breaking changes\n"
                folder.resolve("CHANGELOG.md").writeText(text)
            }
            root.resolve(DUMP).apply { parentFile.mkdirs() }.writeText(API)
            root.resolve("settings.gradle").writeText("")
            root.resolve("build.gradle").writeText(
                """
                plugins { id("mahjongcraft.target-management") }
                com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility.VerifyReleasePolicyTaskKt.registerReleasePolicyCheck(project)
                """.trimIndent() + "\n",
            )
            root.resolve(".gitignore").writeText(".gradle/\nbuild/\n")
            git(root, "init", "--quiet")
            git(root, "add", "--all")
            git(root, "commit", "--quiet", "--no-gpg-sign", "--message", "release")
            git(root, "tag", "--no-sign", "logic/v1.0.0")
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    /** 把 logic 移到下一個開發中的版本。 */
    private fun startNextVersion(root: File) = setVersion(root, "1.0.1-SNAPSHOT")

    /** 改變 logic 的版本。 */
    private fun setVersion(root: File, version: String) {
        val catalog = root.resolve("gradle/libs.versions.toml")
        catalog.writeText(catalog.readText().replace(Regex("logic-version = \".*\""), "logic-version = \"$version\""))
    }

    /** 有一個尚未發布與一個已發布段落的更新說明。 */
    private fun changelog(unreleased: String, released: String): String = listOf("Unreleased" to unreleased, "1.0.0 - 2027-01-15" to released)
        .joinToString("\n", prefix = "# Changelog\n\n") { (heading, entry) -> "## $heading\n\n### Breaking changes\n\n### Deprecated\n\n### Added\n\n$entry\n" }

    /** 執行版本檢查。 */
    private fun run(root: File): GradleRunner = GradleRunner.create()
        .withProjectDir(root)
        .withPluginClasspath()
        .withArguments("verifyReleasePolicy", "--configuration-cache")

    private companion object {
        /** 測試的簽章檔位置。 */
        const val DUMP = "mahjong-logic/logic/api/logic.api"

        /** 發布 1.0.0 時的簽章。 */
        const val API = "public abstract interface class a/Sized {\n\tpublic fun size ()I\n}\n"

        /** 把 `size` 改名後的不相容改動。 */
        const val CHANGE = "$DUMP: removed a/Sized: fun size ()I"
    }
}

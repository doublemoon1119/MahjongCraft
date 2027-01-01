package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.tomlDateTimeTypes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.file.moveAtomically
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource

/** 驗證 client config 的註解保留、原子套用與失敗保護。 */
class MahjongClientConfigStoreTest {
    /** 正式設定檔放在載入器設定檔資料夾內的 MahjongCraft 子資料夾。 */
    @Test
    fun `default path is inside the loader config directory`() {
        val configDirectory = Path.of("game", "config")

        assertEquals(
            expected = configDirectory.resolve("mahjongcraft").resolve("client.toml"),
            actual = MahjongClientConfigStore.defaultConfigPath(configDirectory),
        )
    }

    /** 缺少檔案時應建立正式模板並載入預設值。 */
    @Test
    fun `load creates the annotated default template`() = withTemporaryConfig { store, path ->
        val result = assertIs<MahjongClientConfigUpdateResult.Success>(store.load())

        assertTrue(result.createdDefaultFile)
        assertEquals(MahjongClientConfigState(), result.config)
        assertEquals(0.95, result.config.hudLayout.compactPromptX)
        assertEquals(0.78, result.config.hudLayout.compactPromptY)
        assertTrue(Files.readString(path).contains("# MahjongCraft client configuration."))
        assertTrue(Files.readString(path).contains("compact-prompt-x = 0.95"))
        assertTrue(Files.readString(path).contains("compact-prompt-y = 0.78"))
        assertTrue(Files.readString(path).contains("discard-analysis-y = 0.8"))
        assertTrue(Files.readString(path).contains("automatic-control-status-enabled = true"))
        assertTrue(Files.readString(path).contains("automatic-control-status-x = 0.03"))
        assertTrue(Files.readString(path).contains("automatic-control-status-y = 0.22"))
        assertEquals(1L, store.revision)
    }

    /** 保存完整草稿時應保留既有註解並可重新載入。 */
    @Test
    fun `save preserves comments and applies the complete draft`() = withTemporaryConfig { store, path ->
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
        Files.writeString(
            path,
            Files.readString(path)
                .replace("tile-labels-enabled = false", "tile-labels-enabled   =   false # Inline note") +
                "\n# User note\n",
        )
        val requested = MahjongClientConfigState(
            tileLabelsEnabled = true,
            autoSortHandEnabled = false,
            roomInvitationsEnabled = false,
            hudLayout = MahjongHudLayoutConfig(
                decisionPanelY = 0.25,
                compactPromptX = 0.75,
                compactPromptY = 0.4,
                discardAnalysisY = 0.6,
            ),
            presentationVisibility = MahjongPresentationVisibilityConfig(
                roundInfoEnabled = false,
                discardAnalysisEnabled = false,
                matchingTileHighlightEnabled = false,
            ),
        )

        assertIs<MahjongClientConfigUpdateResult.Success>(store.save(requested))

        val content = Files.readString(path)
        assertTrue(content.contains("# User note"))
        assertTrue(content.contains("tile-labels-enabled   =   true # Inline note"))
        assertTrue(content.contains("auto-sort-hand-enabled = false"))
        assertTrue(content.contains("room-invitations-enabled = false"))
        assertTrue(content.contains("decision-panel-y = 0.25"))
        assertTrue(content.contains("compact-prompt-x = 0.75"))
        assertTrue(content.contains("round-info-enabled = false"))
        assertTrue(content.contains("matching-tile-highlight-enabled = false"))
        assertEquals(requested, store.current)
        assertEquals(2L, store.revision)
        assertEquals(requested, assertIs<MahjongClientConfigUpdateResult.Success>(store.load()).config)
    }

    /** 無法解碼更新後內容時不得覆寫磁碟或 runtime 設定。 */
    @Test
    fun `save failure preserves the previous file and runtime state`() = withTemporaryConfig { store, path ->
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
        val previous = store.current
        val invalid = Files.readString(path) + "\nunknown-field = true\n"
        Files.writeString(path, invalid)

        assertIs<MahjongClientConfigUpdateResult.Failure>(
            value = store.save(previous.copy(tileLabelsEnabled = !previous.tileLabelsEnabled)),
        )

        assertEquals(invalid, Files.readString(path))
        assertEquals(previous, store.current)
        assertEquals(1L, store.revision)
    }

    /** 設定檔有一個值超出範圍時不保存，其他看得懂的設定不會被記憶體中的預設值蓋掉。修好之後可以保存。 */
    @Test
    fun `save keeps a file with an invalid value`() = withTemporaryConfig { store, path ->
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
        val edited = Files.readString(path).replace("auto-sort-hand-enabled = true", "auto-sort-hand-enabled = false")
        val invalid = edited.replace(Regex("(?m)^zoom-percent = \\d+"), "zoom-percent = 131")
        assertNotEquals(edited, invalid)
        Files.writeString(path, invalid)
        val restarted = MahjongClientConfigStore.createForTesting(path)
        assertIs<MahjongClientConfigUpdateResult.Failure>(restarted.load())

        assertIs<MahjongClientConfigUpdateResult.Failure>(restarted.setTileLabelsEnabled(true))
        assertEquals(invalid, Files.readString(path))

        Files.writeString(path, edited)
        assertIs<MahjongClientConfigUpdateResult.Success>(restarted.setTileLabelsEnabled(true))
        assertFalse(restarted.current.autoSortHandEnabled)
    }

    /** 修好設定檔後，依舊內容修改的整份草稿不會蓋掉檔案，而是先改用檔案裡的設定。 */
    @Test
    fun `save loads a repaired file instead of overwriting it`() = withTemporaryConfig { store, path ->
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
        val edited = Files.readString(path).replace("auto-sort-hand-enabled = true", "auto-sort-hand-enabled = false")
        Files.writeString(path, edited.replace(Regex("(?m)^zoom-percent = \\d+"), "zoom-percent = 131"))
        val restarted = MahjongClientConfigStore.createForTesting(path)
        assertIs<MahjongClientConfigUpdateResult.Failure>(restarted.load())
        val draft = restarted.current.copy(tileLabelsEnabled = true)
        val revision = restarted.revision

        Files.writeString(path, edited)
        assertIs<MahjongClientConfigUpdateResult.Failure>(restarted.save(draft))

        assertEquals(edited, Files.readString(path))
        assertFalse(restarted.current.autoSortHandEnabled)
        assertEquals(revision + 1, restarted.revision)
        assertIs<MahjongClientConfigUpdateResult.Success>(restarted.save(restarted.current.copy(tileLabelsEnabled = true)))
    }

    /** 段落標題後面有註解時照樣保存，不會再補一個相同的段落。 */
    @Test
    fun `save accepts a comment after a section header`() = withTemporaryConfig { store, path ->
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
        val commented = Files.readString(path).replace("[mouse-mode]", "[ mouse-mode ] # Camera [and] controls")
        Files.writeString(path, commented)

        assertIs<MahjongClientConfigUpdateResult.Success>(store.setTileLabelsEnabled(true))
        assertEquals(commented.replace("tile-labels-enabled = false", "tile-labels-enabled = true"), Files.readString(path))
    }

    /** 缺少一個欄位時照樣保存：只補上那一行與它的說明註解，其他內容不變。 */
    @Test
    fun `save adds a missing field with its comment and keeps the rest`() = withTemporaryConfig { store, path ->
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
        val template = Files.readString(path)
        val lastFieldBlock = template.substring(
            startIndex = template.indexOf("# Receive chat messages that invite you"),
            endIndex = template.indexOf("room-invitations-enabled = true") + "room-invitations-enabled = true\n\n".length,
        )
        val missing = template.replace(lastFieldBlock, "").replace("tile-labels-enabled = false", "tile-labels-enabled = false # Player note")
        Files.writeString(path, missing)

        assertIs<MahjongClientConfigUpdateResult.Success>(store.save(store.current.copy(tileLabelsEnabled = true)))

        assertEquals(
            expected = missing
                .replace("tile-labels-enabled = false # Player note", "tile-labels-enabled = true # Player note")
                .replace("auto-sort-hand-enabled = true", "auto-sort-hand-enabled = true\n\n" + lastFieldBlock.trimEnd()),
            actual = Files.readString(path),
        )
        assertEquals(store.current, assertIs<MahjongClientConfigUpdateResult.Success>(store.load()).config)
    }

    /** 整個段落都缺少時把範本中的整段補在檔案末尾，保存的值照常寫入。 */
    @Test
    fun `save appends a missing section`() = withTemporaryConfig { store, path ->
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
        val template = Files.readString(path)
        val hudSection = template.substring(template.indexOf("# HUD positions are ratios"))
        Files.writeString(path, template.removeSuffix(hudSection))
        val requested = store.current.copy(hudLayout = store.current.hudLayout.copy(compactPromptX = 0.5))

        assertIs<MahjongClientConfigUpdateResult.Success>(store.save(requested))

        assertEquals(template.replace("compact-prompt-x = 0.95", "compact-prompt-x = 0.5"), Files.readString(path))
        assertEquals(requested, store.current)
    }

    /** 回復預設值在缺少欄位時也能保存。 */
    @Test
    fun `restoring defaults saves when a field is missing`() = withTemporaryConfig { store, path ->
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
        assertIs<MahjongClientConfigUpdateResult.Success>(store.save(store.current.copy(tileLabelsEnabled = true)))
        Files.writeString(path, Files.readString(path).replace("meld-popup-enabled = true\n", ""))

        assertIs<MahjongClientConfigUpdateResult.Success>(store.save(MahjongClientConfigState()))

        assertTrue(Files.readString(path).contains("meld-popup-enabled = true"))
        assertTrue(Files.readString(path).contains("tile-labels-enabled = false"))
        assertEquals(MahjongClientConfigState(), store.current)
    }

    /** 替換設定檔第一次遭拒、第二次成功時，仍完成保存。 */
    @Test
    fun `save succeeds when the file is refused once`() = withTemporaryConfig { _, path ->
        var attempts = 0
        val store = MahjongClientConfigStore.createForTesting(path, timeSource = TestTimeSource()) { temporary, target ->
            attempts += 1
            if (attempts == 1) throw AccessDeniedException(target.toString())
            moveAtomically(temporary, target)
        }
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())

        assertIs<MahjongClientConfigUpdateResult.Success>(store.save(store.current.copy(tileLabelsEnabled = true)))

        assertEquals(2, attempts)
        assertTrue(Files.readString(path).contains("tile-labels-enabled = true"))
    }

    /** 一直無法替換設定檔時回報失敗，保留磁碟與記憶體中的原設定，也不留下暫存檔。 */
    @Test
    fun `save keeps the previous settings when the file cannot be replaced`() = withTemporaryConfig { _, path ->
        val store = MahjongClientConfigStore.createForTesting(path) { _, target -> throw AccessDeniedException(target.toString()) }
        assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
        val content = Files.readString(path)
        val revision = store.revision

        val result = assertIs<MahjongClientConfigUpdateResult.Failure>(store.save(store.current.copy(tileLabelsEnabled = true)))

        assertIs<AccessDeniedException>(result.cause)
        assertEquals(MahjongClientConfigState(), store.current)
        assertEquals(revision, store.revision)
        assertEquals(content, Files.readString(path))
        assertEquals(listOf(path), Files.list(path.parent).use { files -> files.toList() })
    }

    /** 客戶端設定檔不用日期時間型別，理由見 [tomlDateTimeTypes]。 */
    @Test
    fun `client config uses no date time types`() {
        assertEquals(emptySet(), MahjongClientConfigState.serializer().descriptor.tomlDateTimeTypes())
    }

    /**
     * 建立隔離設定路徑並於測試結束後清理。
     *
     * @param block 使用測試 store 與設定檔路徑執行斷言。
     */
    private fun withTemporaryConfig(block: (MahjongClientConfigStore, Path) -> Unit) {
        val directory = Files.createTempDirectory("mahjongcraft-client-config-")
        try {
            val path = directory.resolve("nested/client.toml")
            block(MahjongClientConfigStore.createForTesting(path), path)
        } finally {
            Files.walk(directory).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
            }
        }
    }
}

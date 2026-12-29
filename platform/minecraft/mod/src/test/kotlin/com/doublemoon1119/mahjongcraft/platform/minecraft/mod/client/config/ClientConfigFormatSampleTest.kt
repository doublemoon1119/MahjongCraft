package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * 客戶端設定檔與已提交的標準範例一致，範例也能讀回原本的設定。
 *
 * - 預設設定檔是第一次啟動時寫出的檔案，含完整註解。
 * - 自訂設定檔是在預設設定檔上由設定畫面保存各區段的欄位後的檔案。
 * - 省略欄位的設定檔讀出預設設定。
 */
class ClientConfigFormatSampleTest {
    /** 第一次啟動時寫出的設定檔與範例一致，讀回預設設定。 */
    @Test
    fun `the default client config matches its sample`() {
        withStore { store, path ->
            assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
            assertSample("samples/client-config-defaults.toml", Files.readString(path, StandardCharsets.UTF_8), MahjongClientConfigState())
        }
    }

    /** 保存自訂設定後的設定檔與範例一致，讀回相同的設定。 */
    @Test
    fun `a customized client config matches its sample`() {
        val defaults = MahjongClientConfigState()
        val config = MahjongClientConfigState(
            tileLabelsEnabled = true,
            autoSortHandEnabled = false,
            roomInvitationsEnabled = false,
            hudLayout = defaults.hudLayout.copy(
                decisionPanelY = 0.5,
                automaticControlStatusX = 0.1,
                mouseMode = defaults.hudLayout.mouseMode.copy(actionsX = 0.9),
            ),
            presentationVisibility = defaults.presentationVisibility.copy(roundInfoEnabled = false, tableStatusEnabled = false, meldPopupEnabled = false),
            mouseMode = MouseModeConfig(
                autoEnterEnabled = true,
                zoomPercent = 120,
                pitchDegrees = 50,
                handTilt = MouseModeHandTilt.TILTED_30,
                discardStyle = MouseModeDiscardStyle.DOUBLE_CLICK,
                quickPass = MouseModeQuickInput.RIGHT_CLICK,
                quickDiscardDrawn = MouseModeQuickInput.DOUBLE_CLICK_BLANK,
                wallEnabled = false,
                laidHandsEnabled = true,
                waitsEnabled = false,
                dealInTilesEnabled = false,
                tileProjectionEnabled = false,
                handAnalysisEnabled = false,
                keyHintEnabled = false,
            ),
        )
        withStore { store, path ->
            assertIs<MahjongClientConfigUpdateResult.Success>(store.load())
            assertIs<MahjongClientConfigUpdateResult.Success>(store.save(config))
            assertSample("samples/client-config.toml", Files.readString(path, StandardCharsets.UTF_8), config)
        }
    }

    /** 只寫一個欄位的設定檔讀出預設設定：其他區段與欄位都可以省略。 */
    @Test
    fun `a client config with omitted fields reads as the defaults`() {
        withStore { store, path ->
            Files.writeString(path, "tile-labels-enabled = false\n", StandardCharsets.UTF_8)

            assertEquals(MahjongClientConfigState(), assertIs<MahjongClientConfigUpdateResult.Success>(store.load()).config)
        }
    }

    /**
     * 比對設定檔範例，並確認範例由設定檔存取程式讀回相同的設定。
     *
     * @param samplePath 範例位置。
     * @param written 寫出的設定檔內容。
     * @param expected 範例應讀出的設定。
     */
    private fun assertSample(samplePath: String, written: String, expected: MahjongClientConfigState) {
        FormatContractFiles.assertText(samplePath, written)

        withStore { store, path ->
            Files.write(path, FormatContractFiles.read(samplePath))
            assertEquals(expected, assertIs<MahjongClientConfigUpdateResult.Success>(store.load()).config)
        }
    }

    /**
     * 在獨立的暫存資料夾使用一個設定檔存取程式。
     *
     * @param block 收到存取程式與設定檔位置。
     */
    private fun withStore(block: (MahjongClientConfigStore, Path) -> Unit) {
        val path = createTempDirectory("mahjongcraft-client-config-sample-").resolve("client.toml")
        block(MahjongClientConfigStore.createForTesting(path), path)
    }
}

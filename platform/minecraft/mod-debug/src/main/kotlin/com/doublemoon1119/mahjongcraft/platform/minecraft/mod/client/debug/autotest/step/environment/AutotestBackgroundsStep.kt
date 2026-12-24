package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.MahjongClientConfigScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestBackgroundPack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.holdWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.holdWorldWhen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.pressButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.releaseWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.screenButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.usesKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.waitForScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.seatedScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.GuideScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import org.lwjgl.glfw.GLFW
import java.awt.image.BufferedImage
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * 套用替換背景的測試資源包，確認畫面、HUD 與世界中的面板換成底圖，停用後恢復原本的顏色。
 *
 * - 測試資源包的每張底圖顏色不同，見 [AutotestBackgroundPack]。截圖中找到足夠多完全相同的顏色，才算用了那張底圖。
 * - 停留狀態先從截圖找出一般狀態的位置，再把游標放在那裡。
 * - 不論成敗，最後都還原原本選取的資源包並刪除測試資源包。
 */
internal object AutotestBackgroundsStep : AutotestStep {
    override val id: String = "backgrounds"

    /** 重新載入資源時遊戲會暫停，不能在加速中進行。 */
    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        val packs = client.resourcePackRepository
        val selected = packs.selectedIds.toList()
        client.setScreen(null)
        try {
            AutotestBackgroundPack.write(client.resourcePackDirectory)
            packs.reload()
            if (!context.check("The background test pack is found", packs.isAvailable(AutotestBackgroundPack.ID))) return
            if (!context.selectPacks(selected + AutotestBackgroundPack.ID)) return
            context.checkReplaced()
        } finally {
            withContext(NonCancellable) {
                AutotestCursor.release()
                client.setScreen(null)
                try {
                    context.selectPacks(selected)
                } finally {
                    AutotestBackgroundPack.delete(client.resourcePackDirectory)
                    packs.reload()
                }
            }
        }
        context.openGuide()
        val restored = context.capture("restored") ?: return
        val left = InterfaceBackground.entries.filter { restored.count(AutotestBackgroundPack.centreColor(it)) >= MIN_PIXELS }
        context.check("The default colours return without the pack", left.isEmpty(), "still shown: $left")
        client.setScreen(null)
    }

    /**
     * 選取資源包並重新載入資源，等到載入畫面消失。載入失敗時遊戲會改掉選取的資源包，不再等原本的載入完成。
     *
     * @param ids 要選取的資源包。
     * @return 載入成功而且選取的資源包都啟用時為 true。
     */
    private suspend fun AutotestContext.selectPacks(ids: List<String>): Boolean {
        client.resourcePackRepository.setSelected(ids)
        val reload = client.reloadResourcePacks()
        val finished = waitUntil {
            client.overlay == null && (reload.isDone || client.resourcePackRepository.selectedIds.toList() != ids)
        } &&
            reload.isDone
        val active = client.resourcePackRepository.selectedIds.toList()
        return check("Resources reload with the selected packs", finished && !reload.isCompletedExceptionally && active == ids, "selected $active")
    }

    /** 依序檢查各個畫面、HUD 與世界中的面板。 */
    private suspend fun AutotestContext.checkReplaced() {
        if (!openGuide()) return
        checkShown("guide", InterfaceBackground.SCREEN, InterfaceBackground.TAB, InterfaceBackground.TAB_SELECTED)
        checkHover("guide", InterfaceBackground.TAB, InterfaceBackground.TAB_HOVER)

        GlobalContext.get().get<RuleCatalogueScreenController>().openGeneral()
        if (!check("The rule catalogue opens", waitForScreen("RuleCatalogueScreen"))) return
        checkShown("rule-catalogue", InterfaceBackground.CARD)
        checkHover("rule-catalogue", InterfaceBackground.CARD, InterfaceBackground.CARD_HOVER)

        client.setScreen(null)
        GlobalContext.get().get<MahjongClientConfigScreenController>().openFromCommand()
        if (!check("The config screen opens", waitForScreen("MahjongClientConfigScreen"))) return
        checkShown("config", InterfaceBackground.BUTTON, InterfaceBackground.BUTTON_DISABLED)
        checkHover("config", InterfaceBackground.BUTTON, InterfaceBackground.BUTTON_HOVER)
        if (!check("The HUD layout button is pressed", pressButton(MinecraftClientConfigScreenKeys.EDIT_HUD_LAYOUT))) return
        if (!check("The HUD layout editor opens", waitForScreen("MahjongHudLayoutEditorScreen"))) return
        checkShown("hud-editor", InterfaceBackground.SELECTOR, InterfaceBackground.BUTTON)
        checkHover("hud-editor", InterfaceBackground.SELECTOR, InterfaceBackground.SELECTOR_HOVER)
        checkHudPreviews()
        client.setScreen(null)

        if (!teleport(x = 0.5, y = -60.0, z = 1.5, yaw = 0f, pitch = 35f)) return
        WORLD_PREVIEWS.forEach { preview -> if (!checkWorldPreview(preview)) return }
    }

    /**
     * 在 HUD 版面編輯器依序切換每個 HUD，確認預覽用了底圖，而且和純色背景一樣半透明。
     *
     * 每個 HUD 的預覽位置不同，切到其他 HUD 時的截圖就是它後方原本的畫面。
     */
    private suspend fun AutotestContext.checkHudPreviews() {
        AutotestCursor.placeAt(client, 0, 0)
        val shots = mutableListOf(capture("hud-1") ?: return)
        if (!check("The scenario list opens", pressButton(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SCENARIO_CALL))) return
        checkShown("hud-scenario-list", InterfaceBackground.DROPDOWN)
        checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0)
        HUDS.zipWithNext().forEachIndexed { index, (current, next) ->
            if (!check("The HUD list opens", pressButton(current.first))) return
            checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_DOWN, 0, 0)
            checkNotNull(client.screen).keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0)
            if (!check("The editor switches to HUD ${index + 2}", waitUntil { screenButtons().any { it.message.usesKey(next.first) } })) return
            shots += capture("hud-${index + 2}") ?: return
        }
        AutotestCursor.release()
        HUDS.forEachIndexed { index, (_, background) ->
            if (background == null) return@forEachIndexed
            val pixels = shots.filterIndexed { other, _ -> other != index }
                .maxOf { behind -> shots[index].countBlended(AutotestBackgroundPack.centreColor(background), behind) }
            check("The preview of HUD ${index + 1} shows the ${background.fileName} image half transparent", pixels >= MIN_PIXELS, "$pixels pixels")
        }
    }

    /**
     * 打開攻略。
     *
     * @return 打開時為 true。
     */
    private suspend fun AutotestContext.openGuide(): Boolean {
        GlobalContext.get().get<GuideScreenController>().openFromCommand()
        return check("The guide opens", waitForScreen("GuideScreen"))
    }

    /**
     * 截一張圖，確認指定的背景都用了底圖。
     *
     * @param name 截圖名稱。
     * @param expected 應該出現的背景。
     */
    private suspend fun AutotestContext.checkShown(name: String, vararg expected: InterfaceBackground) {
        val shot = capture(name) ?: return
        expected.forEach { shot.checkBackground(this, name, it) }
    }

    /**
     * 把游標放在一般狀態的位置，確認換成停留狀態的底圖。
     *
     * @param name 目前畫面的名稱，已有同名截圖。
     * @param normal 一般狀態。
     * @param hovered 停留狀態。
     */
    private suspend fun AutotestContext.checkHover(name: String, normal: InterfaceBackground, hovered: InterfaceBackground) {
        val shot = capture("$name-before-hover") ?: return
        val color = AutotestBackgroundPack.centreColor(normal)
        val pixels = (0 until shot.height).flatMap { y -> (0 until shot.width).filter { x -> shot.rgb(x, y) == color }.map { x -> x to y } }
        if (!check("$name has a place to hover", pixels.isNotEmpty())) return
        val (x, y) = pixels[pixels.size / 2]
        AutotestCursor.placeAt(client, x * client.window.guiScaledWidth / shot.width, y * client.window.guiScaledHeight / shot.height)
        waitTicks(SCREEN_SETTLE_TICKS)
        checkShown("$name-hover", hovered)
        AutotestCursor.release()
    }

    /**
     * 停住世界觸發一個演出預覽，推進到面板完整顯示時截圖檢查，再等它播完。
     *
     * @param preview 要觸發的預覽。
     * @return 觸發與播完都正常時為 true。
     */
    private suspend fun AutotestContext.checkWorldPreview(preview: WorldPreview): Boolean {
        val before = onServer { server -> server.presentations().map(Entity::getUUID).toSet() }
        try {
            if (!holdWorld(preview.name)) return false
            val triggeredAt = onServer { server -> server.overworld().gameTime }
            if (!runCheckedCommand(preview.command)) return false
            val spawned = mutableMapOf<UUID, Vec3>()
            val appeared = waitUntil {
                spawned += onServer { server -> server.presentations().filter { it.uuid !in before }.associate { it.uuid to it.position() } }
                spawned.isNotEmpty()
            }
            if (!check("Preview ${preview.name} spawns its panel", appeared)) return false
            val seen = waitUntil { spawned.keys.all { id -> client.level?.entitiesForRendering()?.any { it.uuid == id } == true } }
            if (!check("Preview ${preview.name} reaches the client", seen)) return false
            if (!holdWorldWhen(preview.name) { server -> server.overworld().gameTime >= triggeredAt + preview.captureTicks }) return false
            seatedScreenshot(preview.name, spawned.values.maxBy { it.y })
            savedScreenshot(preview.name)?.checkBackground(this, preview.name, preview.background)
        } finally {
            withContext(NonCancellable) { releaseWorld() }
        }
        val finished = waitUntil { onServer { server -> server.presentations().all { it.uuid in before } } }
        return check("Preview ${preview.name} finishes", finished)
    }

    /**
     * 伺服器上的一次性桌上表演與骰子結果。在伺服器執行緒呼叫。
     *
     * @return 演出實體。
     */
    private fun MinecraftServer.presentations(): List<Entity> = overworld().allEntities.filter { it is TablePresentationEntity || it is DiceRollPresentationEntity }

    /**
     * 等畫面穩定後截圖並讀回。
     *
     * @param name 截圖名稱。
     * @return 截圖。失敗時為 null，已記為一項檢查。
     */
    private suspend fun AutotestContext.capture(name: String): BufferedImage? {
        waitTicks(SCREEN_SETTLE_TICKS)
        return if (screenshot(name)) savedScreenshot(name) else null
    }

    /**
     * 讀回剛截的圖。
     *
     * @param name 截圖名稱。
     * @return 截圖。沒有寫出時為 null，已記為一項檢查。
     */
    private suspend fun AutotestContext.savedScreenshot(name: String): BufferedImage? {
        val file = finishedScreenshot(name)
        val image = file?.let { ImageIO.read(it.toFile()) }
        check("Screenshot $name can be read back", image != null)
        return image
    }

    /**
     * 確認截圖中有指定背景的底圖。有邊框的底圖連同邊框一起檢查。
     *
     * @param context 步驟環境。
     * @param name 截圖名稱。
     * @param background 應該出現的背景。
     */
    private fun BufferedImage.checkBackground(context: AutotestContext, name: String, background: InterfaceBackground) {
        val centre = count(AutotestBackgroundPack.centreColor(background))
        context.check("$name uses the ${background.fileName} image", centre >= MIN_PIXELS, "$centre pixels")
        if (background !in AutotestBackgroundPack.FRAMED) return
        val border = count(AutotestBackgroundPack.borderColor(background))
        context.check("$name keeps the border of the ${background.fileName} image", border >= MIN_PIXELS, "$border pixels")
    }

    /**
     * 計算完全相同顏色的像素。
     *
     * @param color RGB 顏色。
     * @return 像素數量。
     */
    private fun BufferedImage.count(color: Int): Int = (0 until height).sumOf { y -> (0 until width).count { x -> rgb(x, y) == color } }

    /**
     * 計算 [color] 半透明疊在 [behind] 上的像素。
     *
     * @param color RGB 顏色。
     * @param behind 同一個畫面沒有疊上顏色時的截圖。
     * @return 像素數量。
     */
    private fun BufferedImage.countBlended(color: Int, behind: BufferedImage): Int = (0 until height).sumOf { y ->
        (0 until width).count { x -> isBlended(rgb(x, y), color, behind.rgb(x, y)) }
    }

    /**
     * 像素是否為 [color] 以 [BLENDED_OPACITY] 範圍內的不透明度疊在 [behind] 上的結果。
     *
     * @param pixel 像素的 RGB 顏色。
     * @param color 疊上的 RGB 顏色。
     * @param behind 後方的 RGB 顏色。
     * @return 三個色版都符合同一個不透明度時為 true。
     */
    private fun isBlended(pixel: Int, color: Int, behind: Int): Boolean {
        val range = CHANNEL_SHIFTS.map { ((color shr it) and 0xFF) - ((behind shr it) and 0xFF) }
        val change = CHANNEL_SHIFTS.map { ((pixel shr it) and 0xFF) - ((behind shr it) and 0xFF) }
        val length = range.sumOf { it * it }
        if (length < MIN_COLOR_DISTANCE * MIN_COLOR_DISTANCE) return false
        val opacity = range.indices.sumOf { range[it] * change[it] } / length.toDouble()
        return opacity in BLENDED_OPACITY && range.indices.all { abs(change[it] - opacity * range[it]) <= CHANNEL_TOLERANCE }
    }

    /**
     * 讀取一個像素。
     *
     * @param x 水平位置。
     * @param y 垂直位置。
     * @return RGB 顏色。
     */
    private fun BufferedImage.rgb(x: Int, y: Int): Int = getRGB(x, y) and 0xFFFFFF

    /**
     * 一個要檢查的世界演出。
     *
     * @property name 截圖與檢查使用的名稱。
     * @property command 不含開頭斜線的指令。
     * @property captureTicks 觸發後到面板完整顯示的遊戲刻數。
     * @property background 面板應該使用的背景。
     */
    private data class WorldPreview(val name: String, val command: String, val captureTicks: Int, val background: InterfaceBackground)

    /** HUD 版面編輯器可以切換的 HUD，依清單順序。每個都附上名稱的翻譯鍵與它使用的背景，沒有可替換的背景時為 null。 */
    private val HUDS = listOf(
        MinecraftClientConfigScreenKeys.HUD_LAYOUT_DECISION_PANEL to InterfaceBackground.HUD_DECISION,
        MinecraftClientConfigScreenKeys.HUD_LAYOUT_COMPACT_PROMPT to null,
        MinecraftClientConfigScreenKeys.HUD_LAYOUT_DISCARD_ANALYSIS to InterfaceBackground.HUD_ANALYSIS,
        MinecraftClientConfigScreenKeys.HUD_LAYOUT_AUTOMATIC_CONTROL_STATUS to InterfaceBackground.HUD_AUTOMATIC,
    )

    /** 依序觸發的演出：骰子結果，以及胡牌明細、流局與終局三種結算面板。 */
    private val WORLD_PREVIEWS = listOf(
        WorldPreview("dice", "mahjongcraft debug dice 2", captureTicks = 52, background = InterfaceBackground.WORLD_DICE),
        WorldPreview("win-settlement", "mahjongcraft debug win_settlement riichi tsumo", captureTicks = 160, background = InterfaceBackground.SETTLEMENT),
        WorldPreview("exhaustive-draw", "mahjongcraft debug exhaustive_draw_settlement riichi [tenpai=2]", captureTicks = 210, background = InterfaceBackground.SETTLEMENT),
        WorldPreview("match-settlement", "mahjongcraft debug match_settlement", captureTicks = 160, background = InterfaceBackground.SETTLEMENT),
    )

    /** 至少要有這麼多像素才算畫出底圖，避免偶然相同的顏色。 */
    private const val MIN_PIXELS = 100

    /** 紅、綠、藍色版在 RGB 顏色中的位元位置。 */
    private val CHANNEL_SHIFTS = listOf(16, 8, 0)

    /** 視為半透明的不透明度範圍。 */
    private val BLENDED_OPACITY = 0.4..0.9

    /** 疊上的顏色與後方至少要差這麼多，才能分辨不透明度。 */
    private const val MIN_COLOR_DISTANCE = 60

    /** 單一色版允許的誤差，涵蓋捨入與天空亮度的微小變化。 */
    private const val CHANNEL_TOLERANCE = 4.0
}

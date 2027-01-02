package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.render
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.draggedHudRatio
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ControlTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/**
 * 在牌桌上直接拖動各個 HUD。
 *
 * - 全部 HUD 都畫上外框，現在沒有內容的以範例代替。
 * - 放開時馬上保存。復原回到這次開始編輯前的位置，重設回到預設的位置。
 * - 編輯期間的點擊都不會傳到牌桌。
 *
 * @property positions 各個 HUD 的位置。
 * @property examples 現在沒有內容的 HUD 的範例。
 * @property onFinished 編輯結束時的行為。
 */
internal class MouseModeLayoutEditor(
    private val positions: MouseModeHudPositions,
    private val examples: MouseModeLayoutExamples,
    private val onFinished: () -> Unit,
) {
    /**
     * 正在進行的拖動。
     *
     * @property element 被拖動的 HUD。
     * @property offsetX 游標離 HUD 左緣多遠。
     * @property offsetY 游標離 HUD 上緣多遠。
     */
    private data class Drag(val element: MouseModeHudElement, val offsetX: Double, val offsetY: Double)

    /** 這次開始編輯前的位置。沒有在編輯時為 null。 */
    private var original: MouseModeHudLayoutConfig? = null

    /** 是否正在編輯。 */
    val isActive: Boolean get() = original != null

    /** 正在進行的拖動。沒有在拖動時為 null。 */
    private var drag: Drag? = null

    /** 最近一幀各個 HUD 的範圍，位置依它的大小計算。 */
    private var areas: Map<MouseModeHudElement, ScreenRectangle> = emptyMap()

    /** 最近一幀各個 HUD 看得到、可以拖動的範圍。按鈕很多時比 [areas] 寬。 */
    private var outlines: Map<MouseModeHudElement, ScreenRectangle> = emptyMap()

    /** 上方由左至右的重設、復原與完成按鈕。 */
    private var controls: List<RestartableMarqueeButtonWidget> = emptyList()

    /** 按鈕依哪個畫面寬度擺放。 */
    private var controlsWidth = -1

    /** 畫面的大小。 */
    private var screenWidth = 0
    private var screenHeight = 0

    /** 繪製與量測文字的字型。 */
    private val font: Font get() = Minecraft.getInstance().font

    /** 開始編輯。 */
    fun begin() {
        original = positions.current
    }

    /** 結束編輯。已經放開的位置都保存了，還在拖動的回到原位。沒有在編輯時沒有作用。 */
    fun finish() {
        if (!isActive) return
        cancelDrag()
        original = null
        onFinished()
    }

    /**
     * 更新各個 HUD 的範圍與按鈕。
     *
     * @param width 畫面寬度。
     * @param height 畫面高度。
     * @param hand 移到鏡頭前面的手牌。沒有移動手牌時為 null。
     * @param shown 已經顯示在畫面上的資訊的範圍。
     * @param buttons 已經顯示在畫面上的操作按鈕合起來的範圍。沒有按鈕時為 null。
     */
    fun update(
        width: Int,
        height: Int,
        hand: MouseModeHandArea?,
        shown: Map<MouseModeHudElement, ScreenRectangle>,
        buttons: ScreenRectangle?,
    ) {
        screenWidth = width
        screenHeight = height
        areas = MouseModeHudAreas.of(
            layout = MouseModeHudLayout(width, height, positions.current),
            hand = hand,
            shown = shown,
            sizeOf = { examples.size(it, width, height) },
        )
        outlines = if (buttons == null) areas else areas + (MouseModeHudElement.ACTIONS to areas.getValue(MouseModeHudElement.ACTIONS).enclosing(buttons))
        if (width != controlsWidth) {
            controlsWidth = width
            controls = createControls()
        }
        controls[RESET].active = positions.current != MouseModeHudLayoutConfig()
        controls[UNDO].active = positions.current != original
    }

    /** 在畫面上方正中間排列三顆按鈕。 */
    private fun createControls(): List<RestartableMarqueeButtonWidget> {
        val actions = listOf<Pair<Component, () -> Unit>>(
            Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_RESET) to { positions.save(MouseModeHudLayoutConfig()) },
            Component.translatable(MinecraftClientConfigScreenKeys.UNDO) to { original?.let(positions::save) },
            CommonComponents.GUI_DONE to ::finish,
        )
        val width = actions.maxOf { (label, _) -> RestartableMarqueeButtonWidget.buttonWidth(font.width(label)) }
            .coerceIn(1, ((screenWidth - MARGIN * 2 - BUTTON_GAP * (actions.size - 1)) / actions.size).coerceAtLeast(1))
        val left = (screenWidth - width * actions.size - BUTTON_GAP * (actions.size - 1)) / 2
        return actions.mapIndexed { index, (label, press) ->
            RestartableMarqueeButtonWidget.builder(label) { press() }
                .dimensions(left + index * (width + BUTTON_GAP), MARGIN, width, BUTTON_HEIGHT)
                .build()
                .also {
                    it.drawsDarkPlate = true
                    if (index == UNDO) it.setTooltip(Tooltip.create(ControlTooltip.description(Component.translatable(MinecraftMouseModeKeys.LAYOUT_UNDO_DESCRIPTION))))
                }
        }
    }

    /**
     * 畫出範例、外框、名稱與按鈕。
     *
     * @param context 本幀繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     * @param drawn 已經有內容、不需要範例的 HUD。
     * @param awaitsPlayer 是否正在等玩家打牌或選擇。
     */
    fun render(
        context: GuiCanvas,
        mouseX: Int,
        mouseY: Int,
        delta: Float,
        drawn: Set<MouseModeHudElement>,
        awaitsPlayer: Boolean,
    ) {
        areas.forEach { (element, area) -> if (element !in drawn) examples.render(context, element, area) }
        context.layer(OUTLINE_Z) {
            val pointed = drag?.element ?: elementAt(mouseX.toDouble(), mouseY.toDouble())
            outlines.forEach { (element, area) ->
                context.renderOutline(area.left(), area.top(), area.width(), area.height(), if (element == pointed) POINTED_COLOR else OUTLINE_COLOR)
            }
            pointed?.let { element -> outlines[element]?.let { drawName(context, Component.translatable(element.translationKey), it) } }
            controls.forEach { it.render(context, mouseX, mouseY, delta) }
            if (awaitsPlayer) {
                val text = Component.translatable(MinecraftMouseModeKeys.LAYOUT_YOUR_TURN)
                drawPlate(context, text, (screenWidth - plateWidth(text)) / 2, MARGIN + BUTTON_HEIGHT + BUTTON_GAP, POINTED_COLOR)
            }
        }
    }

    /** 在 HUD 上方標示名稱。上方放不下時改到下方。 */
    private fun drawName(context: GuiCanvas, name: Component, area: ScreenRectangle) {
        val width = plateWidth(name)
        val left = (area.left() + (area.width() - width) / 2).coerceIn(0, (screenWidth - width).coerceAtLeast(0))
        val above = area.top() - PLATE_HEIGHT - 1
        drawPlate(context, name, left, if (above >= 0) above else area.bottom() + 1, TEXT_COLOR)
    }

    /** 文字連同底框的寬度。 */
    private fun plateWidth(text: Component): Int = font.width(text) + PLATE_PADDING * 2

    /** 畫出有深色底框的一行文字。 */
    private fun drawPlate(context: GuiCanvas, text: Component, left: Int, top: Int, color: Int) {
        context.fill(left, top, left + plateWidth(text), top + PLATE_HEIGHT, PLATE_COLOR)
        context.drawString(font, text, left + PLATE_PADDING, top + PLATE_PADDING, color)
    }

    /** 游標指著的 HUD。重疊時選較小的，才不會被大的整個蓋住而點不到。 */
    private fun elementAt(mouseX: Double, mouseY: Double): MouseModeHudElement? {
        if (controls.any { it.isMouseOver(mouseX, mouseY) }) return null
        return outlines.entries.filter { it.value.covers(mouseX, mouseY) }.minByOrNull { it.value.width() * it.value.height() }?.key
    }

    /**
     * 按下滑鼠：按按鈕，或開始拖動游標指著的 HUD。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param button 滑鼠按鈕。
     */
    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return
        val pressed = controls.firstOrNull { it.x <= mouseX && mouseX < it.x + it.width && it.y <= mouseY && mouseY < it.y + it.height }
        if (pressed != null) {
            pressed.pressMouseButton(mouseX, mouseY, button)
            return
        }
        val element = elementAt(mouseX, mouseY) ?: return
        val area = areas.getValue(element)
        drag = Drag(element, offsetX = mouseX - area.left(), offsetY = mouseY - area.top())
    }

    /**
     * 拖動 HUD。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     */
    fun mouseDragged(mouseX: Double, mouseY: Double) {
        val current = drag ?: return
        val area = areas[current.element] ?: return
        val (previousX, previousY) = positions.current.positionOf(current.element)
        val moved = positions.current.withPosition(
            element = current.element,
            x = draggedHudRatio((mouseX - current.offsetX).roundToInt(), screenWidth, area.width(), previousX),
            y = draggedHudRatio((mouseY - current.offsetY).roundToInt(), screenHeight, area.height(), previousY),
        )
        positions.preview(moved)
    }

    /** 放開時保存新的位置。沒有在拖動時沒有作用。 */
    fun endDrag() {
        if (drag == null) return
        drag = null
        positions.saveDragged()
    }

    /** 沒有放開就中斷拖動時回到原位。沒有在拖動時沒有作用。 */
    fun cancelDrag() {
        drag = null
        positions.cancelDragged()
    }

    /**
     * 上方一顆按鈕的中心，供自動測試把游標放在上面。
     *
     * @param label 按鈕上的文字。
     * @return 按鈕中心的 GUI 座標。沒有這顆按鈕時為 null。
     */
    fun buttonCenter(label: String): Pair<Int, Int>? = controls.firstOrNull { it.message.string == label }?.let { it.x + it.width / 2 to it.y + it.height / 2 }

    /**
     * 一個 HUD 最近一幀的範圍，供自動測試拖動。
     *
     * @param element HUD。
     * @return 範圍。還沒畫過時為 null。
     */
    fun areaOf(element: MouseModeHudElement): ScreenRectangle? = areas[element]

    private companion object {
        /** 重設按鈕的順序。 */
        const val RESET: Int = 0

        /** 復原按鈕的順序。 */
        const val UNDO: Int = 1

        /** 按鈕與畫面邊緣的距離。 */
        const val MARGIN: Int = 4

        /** 相鄰按鈕的距離。 */
        const val BUTTON_GAP: Int = 4

        /** 按鈕的高度。 */
        const val BUTTON_HEIGHT: Int = 16

        /** 文字底框內側的留白。 */
        const val PLATE_PADDING: Int = 2

        /** 文字底框的高度。 */
        const val PLATE_HEIGHT: Int = 12

        /** 外框、名稱與按鈕畫在範例與倒數等內容上面。 */
        const val OUTLINE_Z: Float = 300f

        /** 外框的顏色。 */
        const val OUTLINE_COLOR: Int = 0xFF8796A3.toInt()

        /** 游標指著或正在拖動的 HUD 外框的顏色。 */
        const val POINTED_COLOR: Int = 0xFFE2B84B.toInt()

        /** 名稱的顏色。 */
        const val TEXT_COLOR: Int = 0xFFFFFFFF.toInt()

        /** 文字底框的顏色。 */
        const val PLATE_COLOR: Int = 0xE0101820.toInt()
    }
}

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.UprightPanelFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongLobbyInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.nameText
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.network.chat.Component

/**
 * 將等待中遊戲渲染成面向觀看者的三行半透明提示面板。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 * @property ruleNames 將規則模組 ID 解析為本地化名稱的 registry。
 * @property configStore 提供 lobby 面板可見性設定。
 */
class MahjongLobbyInfoEntityRenderer(
    context: EntityRendererProvider.Context,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val configStore: MahjongClientConfigStore,
) : CanvasEntityRenderer<MahjongLobbyInfoEntity>(context) {
    private val textRenderer = context.font

    override fun draw(
        entity: MahjongLobbyInfoEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        canvas: WorldCanvas,
        light: Int,
    ) {
        if (!configStore.current.presentationVisibility.lobbyInfoEnabled) return
        val ruleName = ruleNames.nameText(entity.ruleModuleId)
        val lines = listOf(
            Component.translatable(MinecraftRoomScreenKeys.LOBBY_WAITING) to TITLE_COLOR,
            Component.translatable(
                MinecraftRoomScreenKeys.LOBBY_SUMMARY,
                ruleName,
                entity.playerCount,
                entity.maximumPlayerCount,
            ) to if (entity.playerCount >= entity.maximumPlayerCount) FULL_COLOR else TEXT_COLOR,
            Component.translatable(MinecraftRoomScreenKeys.LOBBY_VIEW_DETAILS) to HINT_COLOR,
        )
        WorldPanelDeferral.draw(matrices, canvas) { panelMatrices, panelCanvas ->
            panelMatrices.pushPose()
            panelMatrices.mulPose(UprightPanelFacing.rotation(entityRenderDispatcher, entity.getPosition(tickDelta)))
            panelMatrices.scale(-TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE)
            val lineHeight = textRenderer.lineHeight + LINE_SPACING
            val totalHeight = lines.size * lineHeight
            val maximumWidth = lines.maxOf { textRenderer.width(it.first) }
            WorldPanelRenderer.drawPanel(
                background = InterfaceBackground.WORLD_ROOM_INFO,
                left = -maximumWidth / 2f - PANEL_PADDING,
                top = -totalHeight / 2f - PANEL_PADDING,
                right = maximumWidth / 2f + PANEL_PADDING,
                bottom = totalHeight / 2f + PANEL_PADDING,
                color = BACKGROUND_COLOR,
                z = 0f,
                matrices = panelMatrices,
                canvas = panelCanvas,
            )
            lines.forEachIndexed { index, (line, color) ->
                WorldPanelRenderer.drawText(
                    text = line,
                    x = -textRenderer.width(line) / 2f,
                    y = -totalHeight / 2f + index * lineHeight,
                    color = color,
                    z = TEXT_Z,
                    matrices = panelMatrices,
                    canvas = panelCanvas,
                )
            }
            panelMatrices.popPose()
        }
    }

    private companion object {
        const val TEXT_SCALE = 0.025f
        const val LINE_SPACING = 3
        const val PANEL_PADDING = 6f
        const val TEXT_Z = -0.02f
        const val BACKGROUND_COLOR = 0xB01A2232.toInt()
        const val TITLE_COLOR = 0xFFFFD45A.toInt()
        const val TEXT_COLOR = 0xFFFFFFFF.toInt()
        const val FULL_COLOR = 0xFFFF9D45.toInt()
        const val HINT_COLOR = 0xFFAAAAAA.toInt()
    }
}

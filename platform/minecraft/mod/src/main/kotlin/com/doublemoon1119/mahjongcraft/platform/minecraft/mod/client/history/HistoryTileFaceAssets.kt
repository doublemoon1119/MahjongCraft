package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.component.platform.TransparentTileViewDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileFaceViewDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.toNameText
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import net.minecraft.network.chat.Component

/**
 * 依牌譜回覆的牌面、外觀及特徵取得素材 key。特徵無法解碼時沿用基本牌面與外觀。
 *
 * 呼叫前須先經 [isDisplayableHistoryFace] 驗證。
 *
 * @param registry 牌面與外觀樣式的素材 registry。
 * @param registries 已登記的公開牌面特徵轉換。
 * @return 對應的素材 key。
 */
internal fun TileFaceViewDto.toHistoryAssetKey(
    registry: MinecraftTileAssetRegistry,
    registries: NetworkDtoConverter,
): String = runCatching { toDomain(registries) }
    .getOrElse { TileFaceView(tile = tile.toDomain(), appearanceId = appearanceId) }
    .toAssetKey(registry)

/**
 * 依牌譜回覆的牌面與外觀取得本地化牌名，用於滑鼠提示。只讀基本牌面與外觀，不解碼其他特徵。
 *
 * 呼叫前須先經 [isDisplayableHistoryFace] 驗證。
 *
 * @param displayNames 牌種與外觀樣式的名稱來源。
 * @return 本地化牌名，例如「春」或「赤5萬」。
 */
internal fun TileFaceViewDto.toHistoryNameText(displayNames: TileDisplayNameRegistry): Component = TileFaceView(tile.toDomain(), appearanceId = appearanceId).toNameText(displayNames)

/**
 * 判斷牌譜回覆的牌面能否安全繪製：基本牌面可解析，外觀 ID 格式正確。
 *
 * @return 可以繪製時為 true。
 */
internal fun TileFaceViewDto.isDisplayableHistoryFace(): Boolean = appearanceId?.let(NamespacedId::isValid) != false &&
    runCatching { tile.toDomain() }.isSuccess

/**
 * 牌譜回覆的牌面是否為透明牌。
 *
 * @return 帶有透明牌特徵時為 true。
 */
internal fun TileFaceViewDto.isTransparentHistoryFace(): Boolean = TransparentTileViewDto in views

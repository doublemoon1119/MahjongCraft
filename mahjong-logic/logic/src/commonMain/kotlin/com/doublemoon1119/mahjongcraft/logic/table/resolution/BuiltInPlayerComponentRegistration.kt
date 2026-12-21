package com.doublemoon1119.mahjongcraft.logic.table.resolution

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRoundTransition
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentEffectDefinition
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentLifecycleDefinition
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHand
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import com.doublemoon1119.mahjongcraft.logic.tile.component.BuiltInTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileFaceAccess

/**
 * 登記所有規則共用的玩家組件與它們對牌的效果。
 *
 * [BuiltInPlayerComponents.WINNER_HAND] 每局重設。贏家的立牌與摸牌位依擺法改變姿態：
 * - [WinnerHandPose.CONCEALED]：牌背朝上平躺；
 * - [WinnerHandPose.REVEALED]：牌面朝上平躺，牌面對所有人公開；
 * - [WinnerHandPose.STANDING]：照一般手牌。
 *
 * @param registry 本次執行尚未凍結的組件登記。
 */
@MahjongCraftPlatformApi
fun registerBuiltInPlayerComponents(registry: ComponentRegistrar) {
    registry.register(BuiltInPlayerComponents.WINNER_HAND)
    registry.registerLifecycle(
        definition = ComponentLifecycleDefinition<MahjongPlayer, WinnerHand>(
            component = BuiltInPlayerComponents.WINNER_HAND,
            ownerType = BuiltInComponentOwners.PLAYER,
            appliesTo = { _, _ -> true },
            required = false,
            roundTransition = ComponentRoundTransition.RESET,
            initialValue = { null },
        ),
    )
    registry.registerEffect(
        definition = ComponentEffectDefinition(
            id = "mahjongcraft:tile/effect/winner_hand",
            ownerType = BuiltInComponentOwners.TILE,
            appliesTo = { _, _ -> true },
            resolve = { context ->
                val tileId = context.owner.id
                val holder = context.tableState.players.firstOrNull { player ->
                    player.hand.lastDrawn?.id == tileId || player.hand.tiles.any { it.id == tileId }
                }
                when (holder?.components?.get(BuiltInPlayerComponents.WINNER_HAND)?.pose) {
                    WinnerHandPose.CONCEALED -> ComponentSet.EMPTY.with(BuiltInTileComponents.POSE, TilePose.FACE_DOWN)
                    WinnerHandPose.REVEALED ->
                        ComponentSet.EMPTY
                            .with(BuiltInTileComponents.POSE, TilePose.FACE_UP)
                            .with(BuiltInTileComponents.FACE_ACCESS, TileFaceAccess.Public)
                    WinnerHandPose.STANDING, null -> ComponentSet.EMPTY
                }
            },
        ),
    )
}

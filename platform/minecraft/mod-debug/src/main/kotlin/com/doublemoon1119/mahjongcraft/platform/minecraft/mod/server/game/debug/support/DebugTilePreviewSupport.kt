package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support.DebugRandomness
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.allTileAssetKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.backAppearance
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.normalizedTileAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.server.level.ServerLevel
import java.util.concurrent.CompletableFuture
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 供各 debug command family 共用的臨時牌 entity 與 `tile` 引數支援。
 *
 * 這裡生成的牌刻意不呼叫 `assignToTable`（[MahjongTileEntity.managedByGame] 維持 `false`），client 端
 * `MahjongTileEntityRenderer` 對「自由放置」的牌一律直接讀 entity 自身的 `tileAssetKey`，不像牌局管理中
 * 的牌那樣需要透過 `TableStateSnapshot` 可見性快照才能解析牌面，因此不需要真正的對局資料也能正確顯示
 * 指定的牌面。
 *
 * 本類別不保存任何 command state，也不依賴 debug root 或任何 family command。
 *
 * @property tileAssetRegistry 解析與補全牌面 asset key 的來源，含第三方註冊的 asset key。
 */
class DebugTilePreviewSupport(private val tileAssetRegistry: MinecraftTileAssetRegistry) {
    /**
     * 取得預覽牌蓋著時要畫的牌背外觀。預覽桌沒有規則，沒有指定牌身時使用內建預設外觀。
     *
     * @param assetKey 牌面素材 key。
     * @return 牌背外觀 ID。
     */
    fun backAppearanceId(assetKey: String): String = tileAssetRegistry.backAppearance(assetKey, BuiltInMinecraftTileAppearances.DEFAULT).id

    /**
     * 幫一個子指令節點同時掛上「不帶 `tile` 引數」與「帶 `tile` 引數」兩種執行路徑——省略引數時
     * [onExecute] 收到的 `tileArg` 為 `null`，由呼叫端自行決定預設牌面，見 [resolveAssetKey]。
     *
     * 這裡的 `tile` 是全域固定的素材 asset key（見 [suggestTileAssetKeys]），單純選擇要渲染成什麼
     * 牌面，與任何玩家手牌無關。跟 `InGameCommand` 的 `tile` 引數（依玩家當下手牌動態算出的
     * candidate token，對應一張實體牌）是兩個不同概念，不應合併實作。
     *
     * @param node 要加入兩種執行路徑的 Brigadier 節點。
     * @param onExecute 引數省略或提供時都會呼叫的執行動作。
     * @return 已加入可選 `tile` 引數的節點。
     */
    fun withOptionalTileArgument(
        node: LiteralArgumentBuilder<CommandSourceStack>,
        onExecute: (CommandSourceStack, String?) -> Int,
    ): LiteralArgumentBuilder<CommandSourceStack> = node
        .executes { ctx -> onExecute(ctx.source, null) }
        .then(
            argument(TILE_ARGUMENT, StringArgumentType.word())
                .suggests(::suggestTileAssetKeys)
                .executes { ctx -> onExecute(ctx.source, StringArgumentType.getString(ctx, TILE_ARGUMENT)) },
        )

    /** 預覽用的所有牌面，依 [allTileAssetKeys] 的順序，排除佔位用的 [UNKNOWN_TILE_ASSET_KEY]。 */
    val previewAssetKeys: List<String> get() = tileAssetRegistry.allTileAssetKeys().filterNot { it == UNKNOWN_TILE_ASSET_KEY }

    /**
     * 補全 `tile` 引數：所有牌面的 asset key，排除佔位用的 [UNKNOWN_TILE_ASSET_KEY]。
     *
     * @param context Brigadier 補全查詢情境。此處不讀取其內容。
     * @param builder 收集候選字串並建立回覆的 builder。
     * @return 已建立的候選結果。
     */
    fun suggestTileAssetKeys(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        buildTileAssetKeySuggestions(builder.remaining, previewAssetKeys).forEach(builder::suggest)
        return builder.buildFuture()
    }

    /**
     * 省略 `tile` 引數時隨機抽一個牌面（排除佔位用的 `unknown`），否則正規化呼叫者輸入的字串。
     *
     * @param tileArg 選擇性的牌面 asset key。
     * @return 可用的正規化 asset key。
     */
    fun resolveAssetKey(tileArg: String?): String = tileArg?.normalizedTileAssetKey(tileAssetRegistry)
        ?: previewAssetKeys.random(DebugRandomness.random())

    /**
     * 生成一張自由放置（不掛任何桌子/對局）的臨時牌 entity，理由見類別 KDoc 的牌面說明。
     *
     * @param world 生成牌 entity 的世界。
     * @param placement entity 的位置與朝向。
     * @param pose entity 的牌姿態。
     * @param assetKey entity 顯示的牌面 asset key。
     * @return 已生成並加入世界的臨時牌 entity。
     */
    fun spawnFreeTile(
        world: ServerLevel,
        placement: MahjongTileWallPlacement,
        pose: MahjongTilePose,
        assetKey: String,
    ): MahjongTileEntity {
        val tile = MahjongTileEntity(type = ModEntities.mahjongTile, world = world).apply {
            setUUID(Uuid.random().toJavaUuid())
            placeAt(placement.x, placement.y, placement.z, placement.yaw, 0.0f)
            tilePose = pose
            tileAssetKey = assetKey
        }
        world.addFreshEntity(tile)
        return tile
    }

    companion object {
        /** `tile` 引數名稱。 */
        const val TILE_ARGUMENT: String = "tile"
    }
}

/**
 * 依目前輸入內容，從 [assetKeys] 依原順序挑出 `tile` 引數的補全候選。
 *
 * @param remaining 使用者尚未完成的輸入前綴。
 * @param assetKeys 可供選擇的牌面 asset key。
 * @return 忽略大小寫符合前綴的 key，並維持來源順序。
 */
internal fun buildTileAssetKeySuggestions(
    remaining: String,
    assetKeys: List<String>,
): List<String> = assetKeys.filter { it.startsWith(remaining, ignoreCase = true) }

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo

import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableStructure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongLobbyInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TablePropTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3

/**
 * 準星指到的麻將物件可以顯示哪些資訊，供資訊提示模組（例如 Jade）使用。
 *
 * 只讀用戶端已經收到、而且這位玩家在畫面上本來就看得到的內容，不向伺服器要求其他資料。
 *
 * @property stateStore 本機已收到的對局與房間。
 * @property moduleRegistry 對局設定所屬的規則。
 * @property tileAssetRegistry 素材 key 代表的牌面。
 * @property handTileLayoutController 本人手牌在畫面上的位置。
 * @property text 將資訊組成文字。
 */
class ClientObjectInfo(
    private val stateStore: ClientMahjongStateStore,
    private val moduleRegistry: MahjongModuleRegistry,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val handTileLayoutController: ClientHandTileLayoutController,
    private val text: ClientObjectInfoText,
) {
    /**
     * 牌桌的資訊。結構中的任何一格都可以。
     *
     * @param level 牌桌所在的世界。
     * @param pos 指到的方塊位置。
     * @param state 指到的方塊。
     * @return 一個元素一行。不是麻將桌、沒有房間也沒有對局時為空。
     */
    fun table(level: Level, pos: BlockPos, state: BlockState): List<Component> {
        if (state.block !is MahjongTableBlock) return emptyList()
        val controllerPos = MahjongTableStructure.controllerPosition(
            partPos = pos,
            part = state.getValue(MahjongTableBlock.PART),
            facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING),
        )
        return tableInfo(level, controllerPos)?.let(text::table).orEmpty()
    }

    /**
     * 麻將牌的牌名，見 [ClientObjectInfoText.visibleTileFace]。
     *
     * @param entity 指到的牌。
     * @return 本地化牌名。看不到牌面時為 `null`。
     */
    fun tile(entity: MahjongTileEntity): Component? {
        // 本人手牌畫在自己排列的位置，指到伺服器位置上的空隙時不顯示。
        val display = handTileLayoutController.display(entity)
        if (display != null && (Minecraft.getInstance().hitResult as? EntityHitResult)?.entity !== entity) return null
        val face = if (entity.managedByGame) stateStore.findManagedTileSnapshot(entity)?.face else tileAssetRegistry.findFace(entity.tileAssetKey)
        return ClientObjectInfoText.visibleTileFace(face = face, pose = entity.tilePose, turning = entity.isTurning(display), invisible = entity.isInvisible)?.let(text::tile)
    }

    /**
     * 桌面展示牌的牌名，例如寶牌指示牌。展示牌一律公開。
     *
     * @param entity 指到的展示牌。
     * @return 本地化牌名。隱形或沒有牌面時為 `null`。
     */
    fun tablePropTile(entity: TablePropTileEntity): Component? = if (entity.isInvisible) null else tileAssetRegistry.findFace(entity.assetKey)?.let(text::tile)

    /**
     * 點棒的點數。
     *
     * @param entity 指到的點棒。
     * @return 點數文字。
     */
    fun scoringStick(entity: MahjongScoringStickEntity): Component = text.scoringStick(entity.denomination.points)

    /**
     * 麻將機器人的 AI 策略。
     *
     * @param entity 指到的機器人。
     * @return 策略文字。沒有策略時為 `null`。
     */
    fun bot(entity: MahjongBotEntity): Component? = entity.strategyKey?.let(text::aiStrategy)

    /**
     * 畫面上的牌是否還沒翻到目前的姿態，判斷依據與繪製牌張時相同。
     *
     * @param display 這張牌在本機排列的位置與姿態。不使用本機排列時為 `null`。
     * @return 正在翻面時為 true。
     */
    private fun MahjongTileEntity.isTurning(display: TileDisplayTransform?): Boolean = if (display != null) {
        display.poseDegrees != tilePose.rotationDegrees
    } else {
        animating && animationStartPoseRotationDegrees != animationEndPoseRotationDegrees
    }

    /** 由這張桌子的浮空資訊取得公開桌況。沒有房間也沒有對局時為 `null`。 */
    private fun tableInfo(level: Level, controllerPos: BlockPos): TableObjectInfo? {
        val display = MahjongTileTableLayout.roundInfoDisplayPlacement(controllerPos.x, controllerPos.y, controllerPos.z)
        val displayPosition = Vec3(display.x, display.y, display.z)
        find<MahjongRoundInfoEntity>(level, displayPosition)?.let { round ->
            val players = find<MahjongPlayerInfoEntity>(level, Vec3.atBottomCenterOf(controllerPos))
            return TableObjectInfo.Playing(
                ruleModuleId = round.managedTableId?.let(stateStore::gameSnapshot)?.let { moduleRegistry.getModule(it.config).id },
                playerCount = players?.players.orEmpty().size,
                roundLines = if (round.isInvisible) emptyList() else round.lines,
                offlinePaused = round.offlinePaused,
            )
        }
        return find<MahjongLobbyInfoEntity>(level, displayPosition)?.let { lobby ->
            TableObjectInfo.Waiting(
                ruleModuleId = lobby.ruleModuleId,
                playerCount = lobby.playerCount,
                maximumPlayerCount = lobby.maximumPlayerCount,
            )
        }
    }

    /** 找出固定放在 [position] 的實體，不會取得相鄰牌桌的實體。 */
    private inline fun <reified T : Entity> find(level: Level, position: Vec3): T? = level.getEntitiesOfClass(T::class.java, AABB.ofSize(position, SEARCH_SIZE, SEARCH_SIZE, SEARCH_SIZE))
        .filter { it.position().distanceToSqr(position) <= POSITION_TOLERANCE_SQUARED }
        .minByOrNull { it.position().distanceToSqr(position) }

    private companion object {
        /** 尋找浮空資訊的範圍邊長，以格為單位。 */
        const val SEARCH_SIZE = 1.0

        /** 浮空資訊與預定位置容許的距離平方。同步位置時會有些微誤差。 */
        const val POSITION_TOLERANCE_SQUARED = 0.01
    }
}

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestJadeTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo.ClientObjectInfo
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo.ClientObjectInfoText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftObjectInfoKeys
import net.minecraft.commands.arguments.EntityAnchorArgument
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.uuid.toKotlinUuid

/**
 * 準星指到麻將物件時提供給資訊提示模組的文字，見 [ClientObjectInfo]。
 *
 * - 在進行中的對局檢查：牌桌的每一格給出相同的桌況、AI 角色有策略、蓋著或隱形的牌都沒有牌名。
 * - 把準星移到自己的手牌、蓋著的牌與牌桌上各截一張圖。開發執行載入 Jade 時，圖中會有它的提示框，並檢查提示框的文字。
 * - 需要前一個步驟開好的牌局。檢查期間停住決策計時，牌局不會前進。
 */
internal object AutotestObjectInfoStep : AutotestStep {
    override val id: String = "object-info"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready before reading object information", context.ensureGameRunning())) return
        val hold = context.holdLocalTurn() ?: return
        val player = checkNotNull(context.client.player)
        val yaw = player.yRot
        val pitch = player.xRot
        try {
            context.checkTable()
            context.checkBots()
            context.checkHiddenTiles()
            context.lookAtOwnTile()
            context.lookAtHiddenTile()
            context.lookAtTable()
        } finally {
            player.yRot = yaw
            player.xRot = pitch
            hold.close()
        }
    }

    /** 牌桌結構的每一格都給出同一份桌況。 */
    private suspend fun AutotestContext.checkTable() {
        val expected = waitBriefly { tableLines(AutotestTable.POSITION).size > TABLE_SUMMARY_LINES }
        val lines = tableLines(AutotestTable.POSITION)
        if (!check("The table tells its rule, state and round", expected, lines.toString())) return
        check("The table is told to be in a game", tableText(AutotestTable.POSITION).any { it.isKey(MinecraftObjectInfoKeys.TABLE_PLAYING) }, lines.toString())
        val level = checkNotNull(client.level)
        val parts = BlockPos.betweenClosed(AutotestTable.POSITION.offset(-1, 0, -1), AutotestTable.POSITION.offset(1, 1, 1))
            .map(BlockPos::immutable)
            .filter { level.getBlockState(it).block is MahjongTableBlock }
        val different = parts.filter { tableLines(it) != lines }
        check("Every part of the table tells the same", parts.size > 1 && different.isEmpty(), "${parts.size} parts, different at $different")
    }

    /** 這張牌桌的 AI 角色都有策略。 */
    private suspend fun AutotestContext.checkBots() {
        fun bots() = checkNotNull(client.level).entitiesForRendering().filterIsInstance<MahjongBotEntity>()
        val named = waitBriefly { bots().let { it.isNotEmpty() && it.all { bot -> objectInfo().bot(bot)?.isKey(MinecraftObjectInfoKeys.AI_STRATEGY) == true } } }
        check("Every bot tells its strategy", named, bots().map { objectInfo().bot(it)?.string }.toString())
    }

    /** 蓋著、隱形，或用戶端沒有收到牌面的牌都沒有牌名。 */
    private fun AutotestContext.checkHiddenTiles() {
        val hidden = tableTiles().filter { it.isHidden() }
        val named = hidden.mapNotNull { objectInfo().tile(it)?.string }
        check("No hidden tile tells its name", hidden.isNotEmpty() && named.isEmpty(), "${hidden.size} hidden tiles, named $named")
    }

    /** 看著自己的一張手牌時有牌名，而且就是那張牌的牌面。 */
    private suspend fun AutotestContext.lookAtOwnTile() {
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val tableId = checkNotNull(AutotestTable.tableId)
        val hand = stateStore().gameSnapshot(tableId)?.players?.firstOrNull { it.id == playerId }?.hand?.standingTiles.orEmpty().map { it.id }
        val tile = tableTiles().filter { stateStore().snapshotTileId(it) in hand }.minByOrNull { it.distanceToSqr(checkNotNull(client.player)) }
        if (!check("The player has a tile in hand", tile != null) || tile == null) return
        val looking = waitBriefly {
            lookAt(GlobalContext.get().get<ClientHandTileLayoutController>().adjustedBox(tile).center)
            target() === tile
        }
        if (!check("The player looks at an own tile", looking, "target ${target()}")) return
        val face = stateStore().findManagedTileSnapshot(tile)?.face
        val expected = face?.let(GlobalContext.get().get<ClientObjectInfoText>()::tile)?.string
        val told = objectInfo().tile(tile)?.string
        check("An own tile tells its name", told != null && told == expected, "told $told, expected $expected")
        checkJade(target = tile, expected = listOfNotNull(told))
        screenshot("own-tile")
    }

    /** 看著蓋著的牌時沒有牌名。 */
    private suspend fun AutotestContext.lookAtHiddenTile() {
        val eye = checkNotNull(client.player).eyePosition
        val tile = tableTiles().filter { it.tilePose == MahjongTilePose.FACE_DOWN && !it.isInvisible }.minByOrNull { it.distanceToSqr(eye) }
        if (!check("The table has a face-down tile", tile != null) || tile == null) return
        val looking = waitBriefly {
            lookAt(tile.boundingBox.let { Vec3(it.center.x, it.maxY, it.center.z) })
            (target() as? MahjongTileEntity)?.tilePose == MahjongTilePose.FACE_DOWN
        }
        if (!check("The player looks at a face-down tile", looking, "target ${target()}")) return
        val target = target() as? MahjongTileEntity ?: return
        val told = objectInfo().tile(target)
        check("The face-down tile tells no name", told == null, told?.string)
        checkJade(target = target, expected = emptyList())
        screenshot("hidden-tile")
    }

    /** 看著牌桌。 */
    private suspend fun AutotestContext.lookAtTable() {
        val level = checkNotNull(client.level)
        val eye = checkNotNull(client.player).eyePosition
        val side = Vec3.atCenterOf(AutotestTable.POSITION).let { center -> center.add(eye.subtract(center).multiply(1.0, 0.0, 1.0).normalize()) }
        val looking = waitBriefly {
            lookAt(side)
            (client.hitResult as? BlockHitResult)?.let { level.getBlockState(it.blockPos).block is MahjongTableBlock } == true
        }
        if (!check("The player looks at the table", looking, "target ${client.hitResult?.location}")) return
        val target = (client.hitResult as? BlockHitResult)?.blockPos ?: return
        checkJade(target = target, expected = tableLines(target))
        screenshot("table")
    }

    /**
     * 載入 Jade 時檢查它的提示框：名稱之外的文字就是 [expected]。沒有載入時不檢查。
     *
     * @param target 準星指到的方塊位置或實體。
     * @param expected 應該出現的文字，一個元素一行。
     */
    private suspend fun AutotestContext.checkJade(target: Any, expected: List<String>) {
        if (!GlobalContext.get().get<LoaderPlatform>().isModLoaded(JADE_MOD_ID)) return
        AutotestJadeTooltip.clear()
        val name = if (target is Entity) target.name.string else checkNotNull(client.level).getBlockState(target as BlockPos).block.name.string
        fun told() = AutotestJadeTooltip.linesFor(target)?.filter { line -> line != name }
        val matches = waitBriefly { told() == expected }
        check("Jade shows exactly what the target tells", matches, "shown ${AutotestJadeTooltip.linesFor(target)}, expected $expected")
    }

    /** 等畫面上的內容更新。這些都在幾個 tick 內發生，等太久就是不會發生，直接失敗。 */
    private suspend fun AutotestContext.waitBriefly(condition: suspend () -> Boolean): Boolean = waitUntil(maxTicks = UPDATE_TICKS, condition = condition)

    /** 把本機玩家的準星移到 [position]。 */
    private fun AutotestContext.lookAt(position: Vec3) = checkNotNull(client.player).lookAt(EntityAnchorArgument.Anchor.EYES, position)

    /** @return 準星指到的實體。 */
    private fun AutotestContext.target() = (client.hitResult as? EntityHitResult)?.entity

    /** @return 開局的牌桌上全部的牌。 */
    private fun AutotestContext.tableTiles(): List<MahjongTileEntity> = checkNotNull(client.level).entitiesForRendering().filterIsInstance<MahjongTileEntity>()
        .filter { it.managedTableId == AutotestTable.tableId }

    /** @return 畫面上看不到這張牌的牌面時為 true。 */
    private fun MahjongTileEntity.isHidden(): Boolean = isInvisible || tilePose == MahjongTilePose.FACE_DOWN || stateStore().findManagedTileSnapshot(this)?.face == null

    /** @return [pos] 這一格牌桌的資訊。 */
    private fun AutotestContext.tableText(pos: BlockPos): List<Component> = checkNotNull(client.level).let { objectInfo().table(level = it, pos = pos, state = it.getBlockState(pos)) }

    /** @return [pos] 這一格牌桌的資訊文字。 */
    private fun AutotestContext.tableLines(pos: BlockPos): List<String> = tableText(pos).map(Component::getString)

    /** @return 這段文字的翻譯 key 是 [key] 時為 true。 */
    private fun Component.isKey(key: String): Boolean = (contents as? TranslatableContents)?.key == key

    /** @return 物件資訊。 */
    private fun objectInfo(): ClientObjectInfo = GlobalContext.get().get()

    /** @return 本機已收到的對局。 */
    private fun stateStore(): ClientMahjongStateStore = GlobalContext.get().get()

    /** [waitBriefly] 最多等伺服器與用戶端各跑多少刻，5 秒。 */
    private const val UPDATE_TICKS = 100

    /** Jade 的模組 ID。 */
    private const val JADE_MOD_ID = "jade"

    /** 對局中的牌桌在局況之前的行數：規則與人數、狀態。 */
    private const val TABLE_SUMMARY_LINES = 2
}

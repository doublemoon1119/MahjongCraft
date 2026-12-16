package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.dice

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceRollAnimationSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDicePoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 使用實體呈現擲骰與結果，成功建立後替換指定麻將桌的舊骰子。
 *
 * - 實體使用呼叫者指定的識別碼，屬於呼叫者已登記的投擲，生成時就設為已確認，所以正常擲骰沒有顯示延遲。
 *
 * @property server 這個世界的伺服器，以它解析桌子所在的世界。
 * @property spawnGateway 執行並診斷正式 entity 生成。
 */
class EntityMahjongDiceRollPresenter(
    private val server: MinecraftServer,
    private val spawnGateway: EntitySpawnGateway,
) : MahjongDiceRollPresenter,
    TableWorldEntityClearer {
    /**
     * 驗證 controller 後先建立新骰子。全部成功才移除同桌舊骰子。有開始前等待的骰子在加入世界前就設為隱藏。
     *
     * @param presentation 權威骰子結果、桌位與投擲時間資料。
     * @return 已呈現、找不到相符牌桌，或實體生成失敗的結果。
     */
    override fun present(presentation: MahjongDiceRollPresentation): MahjongDiceRollPresentationResult {
        val world = resolveWorld(presentation.tableLocation) ?: return MahjongDiceRollPresentationResult.TABLE_NOT_FOUND
        val controllerPos = presentation.tableLocation.toBlockPos()
        val table = MahjongTableLookup.find(world, controllerPos, presentation.tableId)
            ?: return MahjongDiceRollPresentationResult.TABLE_NOT_FOUND
        if (table.facing != presentation.tableFacing) {
            return MahjongDiceRollPresentationResult.TABLE_NOT_FOUND
        }
        val placements = MahjongDiceTableLayout.placements(
            controllerX = controllerPos.x,
            controllerY = controllerPos.y,
            controllerZ = controllerPos.z,
            tableId = presentation.tableId,
            tableFacing = presentation.tableFacing,
            throwSide = presentation.throwSide,
            rollSequence = presentation.rollSequence,
            diceCount = presentation.dice.size,
        )
        // 這一場的舊骰子與擁有者已不在場地的別場骰子，都等新的骰子生成成功後才移除。
        val oldDice = ManagedEntityOwnership.classify(
            level = world,
            entities = findManagedDice(world, presentation.tableId, controllerPos),
            tableId = presentation.tableId,
            matchId = presentation.matchId,
            matchOf = MahjongDiceEntity::managedMatchId,
        ).let { scoped -> scoped.requested + scoped.retired }
        val oldStages = findManagedStages(world, presentation.tableId, controllerPos)
        val revealGameTime = world.gameTime + presentation.extraLeadDelayTicks +
            MahjongDiceTableLayout.maxStartDelayTicks(presentation.dice.size) + DiceRollAnimationSpec.DEFAULT_DURATION_TICKS
        val endGameTime = revealGameTime + DiceRollAnimationSpec.EXTRA_VIEWING_TICKS
        val newDice = placements.zip(presentation.dice).map { (placement, dicePresentation) ->
            MahjongDiceEntity(type = ModEntities.mahjongDice, world = world).apply {
                setUUID(dicePresentation.entityId.toJavaUuid())
                moveTo(
                    placement.finalPosition.x,
                    placement.finalPosition.y,
                    placement.finalPosition.z,
                    world.random.nextFloat() * FULL_YAW_DEGREES,
                    0.0f,
                )
                assignToTable(presentation.tableId, presentation.matchId, presentation.rollKey)
                confirmDisplay()
                startRoll(
                    finalPoint = MahjongDicePoint.fromValueOrDefault(dicePresentation.point),
                    seed = dicePresentation.animationSeed,
                    startDelayTicks = presentation.extraLeadDelayTicks + placement.startDelayTicks,
                    startOffset = placement.startOffset,
                    sharedViewingEndGameTime = endGameTime,
                )
            }
        }
        val stage = DiceRollPresentationEntity(type = ModEntities.diceRollPresentation, world = world).apply {
            setUUID(presentation.stageEntityId.toJavaUuid())
            moveTo(
                controllerPos.x + BLOCK_CENTER,
                controllerPos.y + TABLETOP_HEIGHT + DiceRollPresentationEntity.HEIGHT_ABOVE_TABLETOP,
                controllerPos.z + BLOCK_CENTER,
                0.0f,
                0.0f,
            )
            configure(
                tableId = presentation.tableId,
                rollKey = presentation.rollKey,
                points = presentation.dice.map { it.point },
                revealGameTime = revealGameTime,
                endGameTime = endGameTime,
            )
            confirmDisplay()
        }
        val spawnedDice = mutableListOf<MahjongDiceEntity>()
        newDice.forEach { dice ->
            if (!spawnGateway.spawn(world, dice, "dice-roll-die", presentation.tableId)) {
                spawnedDice.forEach(MahjongDiceEntity::discard)
                return MahjongDiceRollPresentationResult.SPAWN_FAILED
            }
            spawnedDice += dice
        }
        if (!spawnGateway.spawn(world, stage, "dice-roll-stage", presentation.tableId)) {
            spawnedDice.forEach(MahjongDiceEntity::discard)
            return MahjongDiceRollPresentationResult.SPAWN_FAILED
        }
        oldDice.forEach(MahjongDiceEntity::discard)
        oldStages.forEach(DiceRollPresentationEntity::discard)
        table.blockEntity.setChanged()
        return MahjongDiceRollPresentationResult.PRESENTED
    }

    /**
     * 清除指定 controller 周圍且 table UUID 相符的正式骰子。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param tableLocation 桌子所在 dimension 與方塊位置。
     * @return 移除的骰子與結果舞台 entity 總數。
     */
    override fun clear(tableId: Uuid, tableLocation: TableLocation): Int = resolveWorld(tableLocation)?.let { clearIn(it, tableId, tableLocation.toBlockPos()) } ?: 0

    /**
     * 以識別碼移除桌子所在世界中已載入的骰子與結果舞台。只移除這兩種實體，識別碼屬於其他實體時不動。
     *
     * @param tableLocation 桌子所在 dimension 與方塊位置。
     * @param entityIds 要移除的實體識別碼。
     * @return 移除的實體數量。世界未載入時為 0。
     */
    override fun discard(tableLocation: TableLocation, entityIds: Collection<Uuid>): Int {
        val world = resolveWorld(tableLocation) ?: return 0
        return entityIds.count { entityId ->
            val entity = world.getEntity(entityId.toJavaUuid())?.takeIf { it is MahjongDiceEntity || it is DiceRollPresentationEntity }
            entity?.discard()
            entity != null
        }
    }

    /** 見 [TableWorldEntityClearer.findIn]。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = findManagedDice(world, tableId, controllerPos) + findManagedStages(world, tableId, controllerPos)

    /**
     * 以明確的世界與桌位清除這張桌子由這個 presenter 管理的實體。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的實體數量。
     */
    override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        val dice = findManagedDice(world, tableId, controllerPos)
        val stages = findManagedStages(world, tableId, controllerPos)
        dice.forEach(MahjongDiceEntity::discard)
        stages.forEach(DiceRollPresentationEntity::discard)
        return dice.size + stages.size
    }

    /**
     * 依位置中的維度識別碼取得這個世界的伺服器上的世界。
     *
     * @param location 包含維度識別碼的桌子位置。
     * @return 相符世界。識別碼無效或世界未載入時為 null。
     */
    private fun resolveWorld(location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        val worldKey = ResourceKey.create(Registries.DIMENSION, identifier)
        return server.getLevel(worldKey)
    }

    /**
     * 查詢桌子附近且所屬桌子 UUID 相符的骰子，不掃描整個維度。
     *
     * @param world 要查詢的世界。
     * @param tableId 預期的麻將桌 UUID。
     * @param controllerPos 查詢範圍中心的控制方塊座標。
     * @return 範圍內屬於該桌的骰子實體。
     */
    private fun findManagedDice(
        world: ServerLevel,
        tableId: Uuid,
        controllerPos: BlockPos,
    ): List<MahjongDiceEntity> = world.getEntitiesOfClass(
        MahjongDiceEntity::class.java,
        AABB(controllerPos).inflate(DICE_SEARCH_HORIZONTAL, DICE_SEARCH_VERTICAL, DICE_SEARCH_HORIZONTAL),
    ) { dice -> dice.managedTableId == tableId }

    /**
     * 查詢桌子附近且所屬桌子 UUID 相符的擲骰結果舞台。
     *
     * @param world 要查詢的世界。
     * @param tableId 預期的麻將桌 UUID。
     * @param controllerPos 查詢範圍中心的控制方塊座標。
     * @return 範圍內屬於該桌的結果舞台。
     */
    private fun findManagedStages(
        world: ServerLevel,
        tableId: Uuid,
        controllerPos: BlockPos,
    ): List<DiceRollPresentationEntity> = world.getEntitiesOfClass(
        DiceRollPresentationEntity::class.java,
        AABB(controllerPos).inflate(DICE_SEARCH_HORIZONTAL, DICE_SEARCH_VERTICAL, DICE_SEARCH_HORIZONTAL),
    ) { stage -> stage.managedTableId == tableId }

    /** @return 桌子位置對應的 Minecraft 方塊座標，不含維度資訊。 */
    private fun TableLocation.toBlockPos(): BlockPos = BlockPos(x, y, z)

    /** 正式骰子建立與查詢使用的固定參數。 */
    private companion object {
        /** 隨機水平角度的完整範圍。 */
        const val FULL_YAW_DEGREES: Float = 360.0f

        /** controller 周圍查詢正式骰子的水平半徑。 */
        const val DICE_SEARCH_HORIZONTAL: Double = 2.0

        /** controller 周圍查詢正式骰子的垂直半徑。 */
        const val DICE_SEARCH_VERTICAL: Double = 2.0

        /** 方塊中心座標偏移。 */
        const val BLOCK_CENTER: Double = 0.5

        /** 麻將桌桌面相對 controller 的高度。 */
        const val TABLETOP_HEIGHT: Double = 1.0
    }
}

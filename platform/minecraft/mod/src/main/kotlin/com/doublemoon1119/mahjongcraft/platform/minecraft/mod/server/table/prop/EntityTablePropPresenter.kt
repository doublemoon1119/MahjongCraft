package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.MatchOwnedTableProp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.TablePropKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropLayoutResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.intersectsTablePropCenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.updateTablePropScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.CenterReservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import kotlinx.coroutines.CancellationException
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 使用 Minecraft entity 差量同步規則桌面物件。
 *
 * - 每個物件由 [TablePropKindRegistry] 裡對應的種類負責生成與辨識。
 * - 內容或幾何無法完整呈現時，清除失效的顯示並回報，不留下部分成功或過時的物件。
 *
 * @property server 這個世界的伺服器，以它解析桌子所在的世界。
 * @property spawnGateway 透過平台入口生成桌面物件 entity。
 * @property kindRegistry 查詢規則桌面物件種類實作。
 */
class EntityTablePropPresenter(
    private val server: MinecraftServer,
    private val spawnGateway: EntitySpawnGateway,
    private val kindRegistry: TablePropKindRegistry,
) : TablePropPresenter,
    TableWorldEntityClearer {
    /** 記錄種類、幾何與生成失敗的診斷。 */
    private val logger = mahjongCraftLogger(EntityTablePropPresenter::class)

    /** 各桌的桌中央預約。只有生效中的預約讓同一場的擺放避開桌中央。 */
    private val centerReservations = mutableMapOf<Uuid, MutableMap<Long, CenterEntry>>()

    /** 最近一次有效描述，供擲骰開始時立即移除已占用中央的物件。 */
    private val scenes = mutableMapOf<Uuid, TablePropPresentation>()

    /** 各桌最近一次成功擺在桌中央的物件，以擺放識別對應實體 UUID。 */
    private val centerEntities = mutableMapOf<Uuid, CenterEntities>()

    /** 每桌最近一次顯示的錯誤，避免相同錯誤在每次更新時洗版。 */
    private val notifiedFailures = mutableMapOf<Uuid, String>()

    override fun resetSession() {
        scenes.clear()
        centerEntities.clear()
        centerReservations.clear()
        notifiedFailures.clear()
    }

    override fun reserveCenterPending(reservation: CenterReservation) {
        centerReservations.getOrPut(reservation.tableId) { mutableMapOf() }.putIfAbsent(reservation.reservationId, CenterEntry(reservation.matchId, active = false))
    }

    override fun activateCenter(reservation: CenterReservation): Boolean {
        val entry = centerReservations[reservation.tableId]?.get(reservation.reservationId) ?: return false
        if (entry.active) return true
        entry.active = true
        clearCenter(reservation.tableId, entry.matchId)
        return true
    }

    override fun releaseCenter(reservation: CenterReservation): Boolean {
        val entries = centerReservations[reservation.tableId] ?: return false
        val released = entries.remove(reservation.reservationId) ?: return false
        if (entries.isEmpty()) centerReservations.remove(reservation.tableId)
        return released.active && !hasActiveCenterReservation(reservation.tableId, released.matchId)
    }

    override fun hasActiveCenterReservation(tableId: Uuid, matchId: Uuid): Boolean = centerReservations[tableId]?.values?.any { it.active && it.matchId == matchId } == true

    /**
     * [matchId] 這一場目前擺在桌中央的物件。
     *
     * @param tableId 桌子 UUID。
     * @param matchId 場次。
     * @return 以擺放識別對應實體 UUID。沒有時為空。
     */
    internal fun centerEntities(tableId: Uuid, matchId: Uuid): Map<String, Uuid> = centerEntities[tableId]?.takeIf { it.matchId == matchId }?.entityIds.orEmpty()

    /**
     * 移除 [matchId] 這一場已在桌中央的規則桌面物件。桌子位置取自最近一次的場景。
     *
     * @param tableId 桌子 UUID。
     * @param matchId 預約所屬的場次。
     */
    private fun clearCenter(tableId: Uuid, matchId: Uuid) {
        centerEntities.remove(tableId)
        val scene = scenes[tableId] ?: return
        val world = resolveWorld(scene.tableLocation) ?: return
        findManagedProps(world, tableId, matchId, scene.tableLocation.toBlockPos()).forEach { prop ->
            val target = prop.target() ?: return@forEach
            val dimensions = kindRegistry.definitions[target.kind]?.dimensionsAt(scene.tileLayout.tileScale) ?: return@forEach
            if (intersectsTablePropCenter(scene.tableLocation, target, dimensions, scene.tileLayout)) prop.entity.discard()
        }
    }

    /**
     * 驗證完整場景後一次套用。任一步驟失敗時移除失效顯示，不影響權威對局。
     *
     * @param presentation 桌子與目標桌面物件的呈現資料。
     * @return 完整呈現、桌子不存在或呈現失敗的結果。
     */
    override fun present(presentation: TablePropPresentation): TablePropPresentationResult {
        val world = resolveWorld(presentation.tableLocation) ?: return TablePropPresentationResult.TABLE_NOT_FOUND
        val controllerPos = presentation.tableLocation.toBlockPos()
        // 延後的重擺由呼叫端以這一場交出，見 TablePropRestoration。
        if (!TablePropSearchArea.entitiesLoaded(world, controllerPos)) return TablePropPresentationResult.WAITING_FOR_CHUNKS
        val table = MahjongTableLookup.find(world, controllerPos, presentation.tableId)
            ?: return TablePropPresentationResult.TABLE_NOT_FOUND
        if (table.facing != presentation.tableFacing) {
            return TablePropPresentationResult.TABLE_NOT_FOUND
        }
        var existing = emptyList<ManagedProp>()
        val spawned = mutableListOf<Entity>()
        val preparedKinds = mutableMapOf<Entity, TablePropKind>()
        try {
            existing = findManagedProps(world, presentation.tableId, presentation.matchId, controllerPos)
            scenes[presentation.tableId] = presentation
            val layout = presentation.targets(kindRegistry.definitions)
            if (layout is TablePropLayoutResult.Invalid) {
                return fail(presentation, world, existing, spawned, "${layout.reason}: ${layout.diagnostic}")
            }
            val plannedTargets = (layout as TablePropLayoutResult.Success).targets
            if (plannedTargets.any { !TablePropSearchArea.contains(controllerPos, it.x, it.y, it.z) }) {
                return fail(presentation, world, existing, spawned, "Table prop is outside the supported search area")
            }
            val targets = plannedTargets.filterNot { target ->
                hasActiveCenterReservation(presentation.tableId, presentation.matchId) && intersectsTablePropCenter(presentation.tableLocation, target, kindRegistry.definitions.getValue(target.kind).dimensionsAt(presentation.tileLayout.tileScale), presentation.tileLayout)
            }
            val applied = updateTablePropScene(
                targets = targets,
                existing = existing.map { it.entity },
                targetOf = { entity -> existing.first { it.entity === entity }.target() },
                create = { target ->
                    val kind = checkNotNull(kindRegistry.find(target.kind))
                    kind.create(world, target)?.let { entity ->
                        if (entity !is MatchOwnedTableProp) {
                            logger.warn("Table prop kind {} created {} without match ownership; not spawning it", kind.id, entity.javaClass.name)
                            return@let null
                        }
                        entity.assignMatchOwner(presentation.tableId, presentation.matchId)
                        spawned += entity
                        preparedKinds[entity] = kind
                        entity
                    }
                },
                spawn = { spawnGateway.spawn(world, it, "table-prop", presentation.tableId) },
                remove = Entity::discard,
                onSpawned = { entity ->
                    preparedKinds.getValue(entity).onSpawned(entity)
                },
            )
            if (!applied) return fail(presentation, world, existing, spawned, "Entity creation or spawn rejected")
            notifiedFailures.remove(presentation.tableId)
            recordCenterEntities(presentation, targets, findManagedProps(world, presentation.tableId, presentation.matchId, controllerPos))
            table.blockEntity.setChanged()
            return TablePropPresentationResult.PRESENTED
        } catch (cancelled: CancellationException) {
            existing.forEach { it.entity.discard() }
            spawned.forEach(Entity::discard)
            throw cancelled
        } catch (failure: Exception) {
            logger.warn("Table prop presentation failed for table {}", presentation.tableId, failure)
            return fail(presentation, world, existing, spawned, failure.message ?: failure.javaClass.simpleName)
        } catch (failure: LinkageError) {
            logger.warn("Table prop extension linkage failed for table {}", presentation.tableId, failure)
            return fail(presentation, world, existing, spawned, failure.javaClass.simpleName)
        }
    }

    /**
     * 記下這次擺在桌中央的物件。
     *
     * @param presentation 剛套用的桌面呈現。
     * @param targets 實際套用的落點。
     * @param props 套用後桌上的物件。
     */
    private fun recordCenterEntities(presentation: TablePropPresentation, targets: List<TablePropTarget>, props: List<ManagedProp>) {
        val centerIds = presentation.placements.filter { it.location is TablePropLocation.Center }.mapTo(mutableSetOf()) { it.id }
        centerIds.retainAll(targets.mapTo(mutableSetOf()) { it.id })
        centerEntities[presentation.tableId] = CenterEntities(
            matchId = presentation.matchId,
            entityIds = props.mapNotNull { prop -> prop.kind.placementIdOf(prop.entity)?.takeIf(centerIds::contains)?.let { it to prop.entity.uuid.toKotlinUuid() } }.toMap(),
        )
    }

    /**
     * 清除無法代表最新桌況的整批顯示，並向附近玩家提示一次。
     *
     * @param presentation 失敗的桌面呈現。
     * @param world 桌子所在世界。
     * @param existing 原有的規則物件。
     * @param spawned 本次已生成的規則物件。
     * @param diagnostic 給管理員查詢的診斷。
     * @return 呈現失敗結果。
     */
    private fun fail(
        presentation: TablePropPresentation,
        world: ServerLevel,
        existing: List<ManagedProp>,
        spawned: List<Entity>,
        diagnostic: String,
    ): TablePropPresentationResult {
        existing.forEach { it.entity.discard() }
        spawned.forEach(Entity::discard)
        centerEntities.remove(presentation.tableId)
        val previousFailure = notifiedFailures.put(presentation.tableId, diagnostic)
        if (previousFailure != diagnostic) logger.warn("Cleared rule props for table {} rule {}: {}", presentation.tableId, presentation.ruleModuleId, diagnostic)
        if (previousFailure == null) {
            world.players().filter { it.distanceToSqr(presentation.tableLocation.x.toDouble(), presentation.tableLocation.y.toDouble(), presentation.tableLocation.z.toDouble()) <= 32.0 * 32.0 }.forEach {
                it.displayClientMessage(Component.translatable(MinecraftMessageKeys.TABLE_RULE_PROPS_UNAVAILABLE).withStyle(ChatFormatting.YELLOW), false)
            }
        }
        return TablePropPresentationResult.SPAWN_FAILED
    }

    override fun forgetMatch(tableId: Uuid, matchId: Uuid) {
        if (scenes[tableId]?.matchId == matchId) forgetTable(tableId)
    }

    /**
     * 清除指定 controller 周圍、屬於 [matchId] 這一場的全部規則桌面物件。記憶體中的場景紀錄只在它屬於這一場時移除。
     *
     * @param tableId 桌子 UUID。
     * @param matchId 要清除的場次。
     * @param tableLocation 桌子位置。
     * @return 被移除的桌面物件數量。
     */
    override fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int {
        if (scenes[tableId]?.matchId == matchId) forgetTable(tableId)
        val world = resolveWorld(tableLocation) ?: return 0
        val props = findManagedProps(world, tableId, matchId, tableLocation.toBlockPos())
        props.forEach { prop -> prop.entity.discard() }
        return props.size
    }

    /**
     * 清除指定 controller 周圍、由這張桌子管理的全部規則桌面物件，不分場次。
     *
     * @param tableId 桌子 UUID。
     * @param tableLocation 桌子位置。
     * @return 被移除的桌面物件數量。
     */
    override fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int {
        forgetTable(tableId)
        return resolveWorld(tableLocation)?.let { clearIn(it, tableId, tableLocation.toBlockPos()) } ?: 0
    }

    /** 見 [TableWorldEntityClearer.findIn]。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = findManagedProps(world, tableId, matchId = null, controllerPos = controllerPos).map { prop -> prop.entity }

    /**
     * 以明確的世界與桌位清除這張桌子由這個 presenter 管理的實體。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的實體數量。
     */
    override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        forgetTable(tableId)
        val props = findManagedProps(world, tableId, matchId = null, controllerPos = controllerPos)
        props.forEach { prop -> prop.entity.discard() }
        return props.size
    }

    /**
     * 移除這張桌子在記憶體中的失敗通知與場景紀錄。桌中央預約由持有者釋放，只在 session 結束時一起清除。
     *
     * @param tableId 桌子 UUID。
     */
    private fun forgetTable(tableId: Uuid) {
        notifiedFailures.remove(tableId)
        scenes.remove(tableId)
        centerEntities.remove(tableId)
    }

    /**
     * 查詢每個已登記種類在桌子結構附近、由這張桌子（與這一場）管理的 entity。
     *
     * 種類回傳的 entity 再以 [MatchOwnedTableProp] 核對擁有者，見 [ManagedEntityOwnership.scopeToMatch]；沒有實作的 entity
     * 不屬於任何一場，在請求場次的查詢裡移除。
     *
     * @param world 桌子所在伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 場次。null 表示不分場次（只用在整張桌子的清除）。
     * @param controllerPos controller 方塊位置。
     * @return entity 與負責種類配對的清單。
     */
    private fun findManagedProps(world: ServerLevel, tableId: Uuid, matchId: Uuid?, controllerPos: BlockPos): List<ManagedProp> {
        val searchBox = TablePropSearchArea.box(controllerPos)
        return kindRegistry.kinds.flatMap { kind ->
            ManagedEntityOwnership.scopeToMatch(world, kind.findManaged(world, tableId, searchBox), tableId, matchId) { entity ->
                (entity as? MatchOwnedTableProp)?.managedMatchId
            }.map { entity -> ManagedProp(kind, entity) }
        }
    }

    /**
     * 由版本無關 dimension ID 取得這個世界的伺服器上的世界。
     *
     * @param location 桌子位置。
     * @return 對應的已載入伺服器世界。無法解析時為 null。
     */
    private fun resolveWorld(location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        val worldKey = ResourceKey.create(Registries.DIMENSION, identifier)
        return server.getLevel(worldKey)
    }

    /**
     * 將版本無關 table location 轉回 Minecraft 方塊座標。
     *
     * @return 對應的 Minecraft 方塊位置。
     */
    private fun TableLocation.toBlockPos(): BlockPos = BlockPos(x, y, z)

    /**
     * 桌上一個既有的規則桌面物件與負責它的種類。
     *
     * @property kind 解讀變體及搜尋該 entity 的桌面物件種類。
     * @property entity 桌上已存在的 Minecraft entity。
     */
    private class ManagedProp(
        val kind: TablePropKind,
        val entity: Entity,
    ) {
        /**
         * 讀出目前的身分與落點。種類認不得變體時為 null。
         *
         * @return entity 對應的桌面物件目標。無法辨識變體時為 null。
         */
        fun target(): TablePropTarget? {
            val id = kind.placementIdOf(entity) ?: return null
            val ruleModuleId = kind.ruleModuleIdOf(entity) ?: return null
            val content = kind.contentOf(entity) ?: return null
            return TablePropTarget(
                id = id,
                ruleModuleId = ruleModuleId,
                kind = kind.id,
                content = content,
                x = entity.x,
                y = entity.y,
                z = entity.z,
                yaw = entity.yRot,
            )
        }
    }
}

/**
 * 一張桌子擺在桌中央的物件。
 *
 * @property matchId 物件所屬的場次。
 * @property entityIds 以擺放識別對應實體 UUID。
 */
private class CenterEntities(val matchId: Uuid, val entityIds: Map<String, Uuid>)

/**
 * 一份桌中央預約的紀錄。
 *
 * @property matchId 預約所屬的場次。
 * @property active 是否已生效。
 */
private class CenterEntry(val matchId: Uuid, var active: Boolean)

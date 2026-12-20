package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityType
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 受管理牌實體的 UUID 與查找。
 *
 * - 同一個種子開的兩場有相同的邏輯牌識別碼；實體 UUID 由「場次 + 邏輯牌識別碼」導出，兩場的牌不會撞號。
 * - 邏輯牌識別碼與場次另外記在實體上，伺服器與客戶端都以它們對應權威狀態，不以實體 UUID 對應。
 * - 自由放置的牌不經這裡。
 */
object ManagedTileEntityIds {
    /**
     * 導出一張受管理牌的實體 UUID。同樣的場次與邏輯牌識別碼永遠得到同一個 UUID。
     *
     * @param matchId 牌所屬的場次。
     * @param tileId 邏輯牌識別碼。
     * @return 實體 UUID。
     */
    fun entityId(matchId: Uuid, tileId: Uuid): Uuid = UUID.nameUUIDFromBytes(NAMESPACE + matchId.toByteArray() + tileId.toByteArray()).toKotlinUuid()

    /**
     * 建立一張受管理的牌，尚未加入世界。實體 UUID 由 [matchId] 與 [tileId] 導出。
     *
     * @param type 麻將牌實體型別。
     * @param level 牌所在的伺服器世界。
     * @param tableId 所屬麻將桌。
     * @param matchId 所屬場次。
     * @param tileId 邏輯牌識別碼。
     * @param tileScale 所屬牌桌規則的牌縮放倍率。
     * @return 新的牌實體。
     */
    fun create(
        type: EntityType<out MahjongTileEntity>,
        level: ServerLevel,
        tableId: Uuid,
        matchId: Uuid,
        tileId: Uuid,
        tileScale: Double,
    ): MahjongTileEntity = MahjongTileEntity(type = type, world = level).apply {
        setUUID(entityId(matchId, tileId).toJavaUuid())
        assignToTable(tableId, matchId, tileId, tileScale)
    }

    /**
     * 找出 [matchId] 這一場的 [tileId] 這張牌。
     *
     * @param level 牌所在的伺服器世界。
     * @param matchId 請求的場次。
     * @param tileId 邏輯牌識別碼。
     * @return 屬於這一場、邏輯牌識別碼相符且還在世界中的牌。沒有時為 null。
     */
    fun find(level: ServerLevel, matchId: Uuid, tileId: Uuid): MahjongTileEntity? = (level.getEntity(entityId(matchId, tileId).toJavaUuid()) as? MahjongTileEntity)
        ?.takeIf { tile -> !tile.isRemoved && tile.managedMatchId == matchId && tile.logicalTileId == tileId }

    /** 導出 UUID 時放在前面的固定位元組，與其他名稱式 UUID 分開。 */
    private val NAMESPACE = "mahjongcraft:managed-tile".encodeToByteArray()
}

/**
 * 以邏輯牌識別碼索引受管理的牌。沒有邏輯牌識別碼的牌不列入。
 *
 * @return 邏輯牌識別碼到牌實體的對應。
 */
fun Iterable<MahjongTileEntity>.associateByLogicalTileId(): Map<Uuid, MahjongTileEntity> = mapNotNull { tile -> tile.logicalTileId?.let { it to tile } }.toMap()

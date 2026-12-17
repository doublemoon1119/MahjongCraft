package com.doublemoon1119.mahjongcraft.example.minecraft.mod.table

import com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla.ExampleEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.MatchOwnedTableProp
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import kotlin.uuid.Uuid

/**
 * 範例攤牌使用的桌面籌碼 entity。
 *
 * 它只由桌面物件同步器管理，不接受玩家互動，也不保存正式牌張身分。
 *
 * @param type Minecraft 實體類型。
 * @param world entity 所屬世界。
 */
class ExampleHandRevealChipEntity(
    type: EntityType<out ExampleHandRevealChipEntity>,
    world: Level,
) : ExampleEntity(type, world),
    MatchOwnedTableProp {
    /** 所屬桌子 UUID。 */
    override var managedTableId: Uuid? = null
        private set

    /** 所屬場次 UUID。 */
    override var managedMatchId: Uuid? = null
        private set

    /** 桌面物件同步使用的穩定識別碼。 */
    var placementId: String = ""

    /** 建立此籌碼的規則模組。 */
    var tablePropRuleModuleId: String = ""

    init {
        setNoGravity(true)
        noPhysics = true
    }

    override fun assignMatchOwner(tableId: Uuid, matchId: Uuid) {
        managedTableId = tableId
        managedMatchId = matchId
    }

    /** 伺服器端每個 tick 確認擁有者仍是場地目前的場次，不是就移除自己。 */
    override fun tick() {
        if (!level().isClientSide && MatchOwnedTableProp.isOwnerGone(level() as ServerLevel, this)) return discard()
        super.tick()
    }

    /** 晶片不阻擋其他實體。 */
    override fun canBeCollidedWith(): Boolean = false

    /** 晶片不參與實體推擠。 */
    override fun isPushable(): Boolean = false

    /** 晶片不能被玩家點選。 */
    override fun isPickable(): Boolean = false

    /** 保存桌面同步所需的管理身分：所屬桌子與場次、桌面物件 ID 與建立它的規則。 */
    override fun addAdditionalSaveData(nbt: CompoundTag) {
        managedTableId?.let { nbt.putString(NBT_KEY_TABLE_ID, it.toString()) }
        managedMatchId?.let { nbt.putString(NBT_KEY_MATCH_ID, it.toString()) }
        nbt.putString(NBT_KEY_PLACEMENT_ID, placementId)
        nbt.putString(NBT_KEY_RULE_MODULE_ID, tablePropRuleModuleId)
    }

    /** 還原桌面同步所需的管理身分。欄位缺少或 ID 無效時留空，擁有者判斷會移除它。 */
    override fun readAdditionalSaveData(nbt: CompoundTag) {
        managedTableId = Uuid.parseOrNull(nbt.getString(NBT_KEY_TABLE_ID))
        managedMatchId = Uuid.parseOrNull(nbt.getString(NBT_KEY_MATCH_ID))
        placementId = nbt.getString(NBT_KEY_PLACEMENT_ID)
        tablePropRuleModuleId = nbt.getString(NBT_KEY_RULE_MODULE_ID)
    }

    private companion object {
        /** 所屬桌子 UUID 的保存鍵。 */
        const val NBT_KEY_TABLE_ID = "TableId"

        /** 所屬場次 UUID 的保存鍵。 */
        const val NBT_KEY_MATCH_ID = "MatchId"

        /** 桌面物件 ID 的保存鍵。 */
        const val NBT_KEY_PLACEMENT_ID = "PlacementId"

        /** 建立此籌碼的規則模組 ID 的保存鍵。 */
        const val NBT_KEY_RULE_MODULE_ID = "RuleModuleId"
    }
}

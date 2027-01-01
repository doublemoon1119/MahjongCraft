package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.AnimatedMahjongEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedTableNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.RecheckedManagedEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readBoolean
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import kotlin.uuid.Uuid

/**
 * 多選 rule decision／動作選牌（`maxCount > 1`）期間，決策玩家手牌上方的可互動確認面板。右鍵即送出目前已選取的牌。
 *
 * - 純粹的互動目標，本身不攜帶選取內容。選取狀態只存在決策玩家自己的 client。
 * - 伺服器端互動不需要任何邏輯。實際送出仍走既有的 `decisionSelection` channel，
 *   見 `PlayerDecisionHudController` 對這個 entity 類型的 client 端攔截處理。
 * - 與 [MahjongTileEntity] 一樣有碰撞箱、可被右鍵互動（覆寫 [isPickable]）。[MahjongRoundInfoEntity] 則是純視覺、不可互動。
 *
 * **一個確認面板由多個 instance 拼成**：
 *
 * - `EntityMahjongTileSelectionConfirmPresenter` 一次生成 `MahjongTileTableLayout.TILE_SELECTION_CONFIRM_SEGMENT_COUNT` 個，
 *   沿面板文字方向並排，位置固定。
 * - 原版碰撞箱的寬度（[WIDTH]）同時套用在水平兩軸，無法只在文字方向寬、法線方向薄。
 *   用多個 [WIDTH] 很小的 instance 拼起來，每個 instance 往法線方向多凸出的範圍就很小。
 * - 只有 [isPrimary] 那個 instance 畫出文字與背景（見 `MahjongTileSelectionConfirmEntityRenderer`），其餘只提供可點擊範圍。
 * - 每個 instance 是否回應右鍵由 [isActive] 決定。它每幀依實際渲染出的文字寬度重新計算，讓可點擊範圍貼合顯示的文字。
 *
 * @param type Minecraft entity 類型。
 * @param world 實體所屬世界。
 */
class MahjongTileSelectionConfirmEntity(
    type: EntityType<out MahjongTileSelectionConfirmEntity>,
    world: Level,
) : AnimatedMahjongEntity<Nothing>(type, world),
    RecheckedManagedEntity {
    /**
     * 這個確認面板屬於哪位玩家。透過原版 entity tracking 廣播給範圍內所有玩家（Minecraft 沒有內建的
     * per-player 專屬同步機制），只有本人的 client 才會實際畫出來——其他人的 client 什麼都不畫，等於
     * 視覺上對他們不存在，見 `MahjongTileSelectionConfirmEntityRenderer`。
     *
     * **已知取捨**：改過的客戶端仍讀得到這個 entity 的存在與位置，等於能推測出「這位玩家目前正在
     * 選牌」。自己回合的決策（目前唯一的使用場景）本來就公開輪到誰，影響有限，若未來用在反應類
     * （碰/吃/槓/榮和資格詢問）這種刻意隱藏決策對象的情境，才需要重新評估要不要改用只送給本人連線的
     * per-player 封包。
     */
    var holderId: Uuid?
        get() = entityData[HOLDER_ID].takeIf(String::isNotBlank)?.let { encoded -> parseCanonicalUuidOrNull(encoded) }
        private set(value) = entityData.set(HOLDER_ID, value?.toString().orEmpty())

    /** 正式牌局所屬麻將桌。未指派時為 `null`，供伺服器端依 [MahjongRoundInfoEntity.managedTableId] 同款模式查找既有 entity。 */
    override var managedTableId: Uuid?
        get() = entityData[MANAGED_TABLE_ID].takeIf(String::isNotBlank)?.let { encoded -> parseCanonicalUuidOrNull(encoded) }
        private set(value) = entityData.set(MANAGED_TABLE_ID, value?.toString().orEmpty())

    /**
     * 所屬場次。同步給客戶端，由面板送出的選擇帶著它，讓伺服器拒絕舊場面板點下去的操作。
     *
     * 不寫進存檔：面板是暫時的，從存檔載入時沒有場次，判斷為擁有者不在而移除。
     */
    var managedMatchId: Uuid?
        get() = entityData[MANAGED_MATCH_ID].takeIf(String::isNotBlank)?.let { encoded -> parseCanonicalUuidOrNull(encoded) }
        private set(value) = entityData.set(MANAGED_MATCH_ID, value?.toString().orEmpty())

    /**
     * 面板所屬決策的提示決策鍵。同步給客戶端：客戶端只在它與目前提示的鍵相同時用這個面板確認選擇。
     *
     * 不寫進存檔，理由同 [managedMatchId]。
     */
    var decisionKey: String?
        get() = entityData[DECISION_KEY].takeIf(String::isNotEmpty)
        private set(value) = entityData.set(DECISION_KEY, value.orEmpty())

    /** 這一組拼湊面板中唯一負責實際畫出文字／背景的 instance。其餘只提供碰撞箱，見類別 KDoc。 */
    var isPrimary: Boolean
        get() = entityData[IS_PRIMARY]
        private set(value) = entityData.set(IS_PRIMARY, value)

    /**
     * 這個 instance 在整組拼湊面板中沿排列方向的位置索引（`0` 到
     * `MahjongTileTableLayout.TILE_SELECTION_CONFIRM_SEGMENT_COUNT` - 1），供
     * `MahjongTileSelectionConfirmEntityRenderer` 換算成 [MahjongTileTableLayout.tileSelectionConfirmSegmentAlongOffset]
     * 後跟目前實際文字寬度比對，決定 [isActive]。
     */
    var segmentIndex: Int
        get() = entityData[SEGMENT_INDEX]
        private set(value) = entityData.set(SEGMENT_INDEX, value)

    /**
     * 這個 instance 目前是否落在目前實際文字寬度範圍內、要回應右鍵——僅供本地 client 使用，不追蹤也不
     * 持久化，跟 [MahjongTileEntity] 的描邊提示欄位一樣是「純本地 client、不同步」的欄位模式。
     * `MahjongTileSelectionConfirmEntityRenderer` 每幀依目前實際渲染出的文字寬度重新計算並寫入這個值。
     * 伺服器與尚未收到任何一幀計算結果的 client（例如剛生成的那一刻）落回預設 `true`。
     */
    var isActive: Boolean = true

    /** 面板所屬的決策。只在伺服器端記下，不同步也不寫進存檔，理由同 [managedMatchId]。 */
    private var decision: PlayerDecisionIdentity? = null

    init {
        setNoGravity(true)
    }

    /**
     * 以所屬場次與決策判斷擁有者，見 [ManagedEntityOwnership.ofPlayerDecision]。
     *
     * - 自己送出的選擇被採用時，由明確的清除呼叫立即移除。
     * - 逾時代為選擇、強制自動操作、這局結束等讓持有玩家目前的決策不再是 [decision] 的情況，由這裡在下一個 tick 移除。
     */
    override fun managedOwnership(level: ServerLevel): ManagedOwnership = ManagedEntityOwnership.ofPlayerDecision(
        level = level,
        tableId = managedTableId,
        matchId = managedMatchId,
        playerId = holderId,
        decision = decision,
    )

    /** 純互動用途，不提供物理阻擋、不參與推擠。 */
    override fun canBeCollidedWith(): Boolean = false

    override fun isPushable(): Boolean = false

    /** 允許玩家視線 raycast 選取，以執行右鍵確認送出。見 [isActive]。 */
    override fun isPickable(): Boolean = !isInvisible && !isRemoved && isActive

    /**
     * 指派這個確認面板屬於哪位玩家、哪張桌子與場次、在整組拼湊面板中的位置索引（見 [segmentIndex]），並標記
     * 是否為負責顯示的那個 instance（見 [isPrimary]）。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param matchId 所屬場次 UUID。
     * @param playerId 可互動確認面板的玩家 UUID。
     * @param decisionKey 面板所屬決策的提示決策鍵。
     * @param decision 面板所屬的決策。
     * @param segmentIndex 此面板片段在排列中的索引。
     * @param isPrimary 是否為負責繪製面板的主要片段。
     */
    fun assignToHolder(
        tableId: Uuid,
        matchId: Uuid,
        playerId: Uuid,
        decisionKey: String,
        decision: PlayerDecisionIdentity,
        segmentIndex: Int,
        isPrimary: Boolean,
    ) {
        check(!level().isClientSide) { "Confirm panel holder must be assigned by the server" }
        managedTableId = tableId
        managedMatchId = matchId
        holderId = playerId
        this.decisionKey = decisionKey
        this.decision = decision
        this.segmentIndex = segmentIndex
        this.isPrimary = isPrimary
    }

    /**
     * 確認面板沒有專屬瞬間動畫。
     *
     * @param step 不支援的自訂動畫步驟（型別本身為 `Nothing`）。
     */
    override fun applyCustomStep(step: Nothing) = error("Tile selection confirm panel has no custom animation step")

    /**
     * 確認面板不支援位移動畫。
     *
     * @param step 不支援的位移動畫步驟。
     * @param startGameTime 位移動畫原定的絕對開始時間。此 entity 不接受該步驟。
     */
    override fun applyPlayMotion(step: AnimationStep.PlayMotion, startGameTime: Long) = error("Tile selection confirm panel does not support motion animation")

    /**
     * 確認面板沒有可序列化的專屬動畫。
     *
     * @param step 不支援的自訂動畫步驟（型別本身為 `Nothing`）。
     * @param nbt 動畫步驟原定寫入的 NBT。此 entity 不接受該步驟。
     */
    override fun serializeCustomStep(step: Nothing, nbt: CompoundTag) = error("Tile selection confirm panel has no custom animation step")

    /**
     * 確認面板沒有可還原的專屬動畫。
     *
     * @param nbt 動畫步驟原定讀取的 NBT。此 entity 不接受自訂動畫步驟。
     */
    override fun deserializeCustomStep(nbt: CompoundTag): Nothing = error("Tile selection confirm panel has no custom animation step")

    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(HOLDER_ID, "")
        data.define(MANAGED_TABLE_ID, "")
        data.define(MANAGED_MATCH_ID, "")
        data.define(DECISION_KEY, "")
        data.define(IS_PRIMARY, true)
        data.define(SEGMENT_INDEX, 0)
    }

    /**
     * 從世界存檔還原面板持有者、桌子及拼湊片段資料。
     *
     * @param nbt entity 的持久化資料。
     */
    override fun readSavedData(nbt: CompoundTag) {
        holderId = nbt.readString(NBT_KEY_HOLDER_ID)
            .takeIf(String::isNotBlank)
            ?.let { encoded -> parseCanonicalUuidOrNull(encoded) }
        managedTableId = ManagedTableNbt.read(nbt)
        isPrimary = nbt.readBoolean(NBT_KEY_IS_PRIMARY)
        segmentIndex = nbt.readInt(NBT_KEY_SEGMENT_INDEX)
    }

    /**
     * 將面板持有者、桌子及拼湊片段資料寫入世界存檔。
     *
     * @param nbt 接收 entity 持久化資料的 NBT。
     */
    override fun writeSavedData(nbt: CompoundTag) {
        holderId?.let { nbt.putString(NBT_KEY_HOLDER_ID, it.toString()) }
        ManagedTableNbt.write(nbt, managedTableId)
        nbt.putBoolean(NBT_KEY_IS_PRIMARY, isPrimary)
        nbt.putInt(NBT_KEY_SEGMENT_INDEX, segmentIndex)
    }

    companion object {
        /**
         * 碰撞箱寬度（同時套用在水平兩軸，見 [EntityType] 註冊處的 `EntityDimensions.fixed`），固定值、
         * 刻意很小——這是拼湊面板單一 instance 的大小，見類別 KDoc「多個 instance 拼湊」的設計。跟
         * `MahjongTileTableLayout.TILE_SELECTION_CONFIRM_SEGMENT_SPACING` 數值必須一致，否則拼起來的
         * instance 之間會有沒有碰撞箱涵蓋的縫隙。
         */
        const val WIDTH: Float = 0.3f

        /** 面板高度，固定值，理由同 [WIDTH]。 */
        const val HEIGHT: Float = 0.5f

        /** 面板持有者 UUID 的世界存檔 key。 */
        private const val NBT_KEY_HOLDER_ID = "HolderId"

        /** 是否為主要顯示片段的世界存檔 key。 */
        private const val NBT_KEY_IS_PRIMARY = "IsPrimary"

        /** 拼湊片段索引的世界存檔 key。 */
        private const val NBT_KEY_SEGMENT_INDEX = "SegmentIndex"

        /** 同步所屬玩家 UUID。空字串表示尚未指派。 */
        private val HOLDER_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileSelectionConfirmEntity::class.java, EntityDataSerializers.STRING)

        /** 同步這個 instance 是否為負責顯示的那一個。見 [isPrimary]。 */
        private val IS_PRIMARY: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongTileSelectionConfirmEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步所屬麻將桌 UUID。空字串表示尚未指派。 */
        private val MANAGED_TABLE_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileSelectionConfirmEntity::class.java, EntityDataSerializers.STRING)

        /** 同步所屬場次 UUID。空字串表示未指派。 */
        private val MANAGED_MATCH_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileSelectionConfirmEntity::class.java, EntityDataSerializers.STRING)

        /** 同步所屬決策的提示決策鍵。空字串表示未指派。 */
        private val DECISION_KEY: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongTileSelectionConfirmEntity::class.java, EntityDataSerializers.STRING)

        /** 同步這個 instance 在整組拼湊面板中的位置索引。見 [segmentIndex]。 */
        private val SEGMENT_INDEX: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(MahjongTileSelectionConfirmEntity::class.java, EntityDataSerializers.INT)
    }
}

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationEffectEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.ExhaustiveDrawSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.MatchSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongLobbyInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRulerEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongSoundTimelineEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileSelectionConfirmEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TablePropTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.RegisteredEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.MahjongEntityTypes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.BuiltInTablePropDefinitions
import net.minecraft.core.registries.Registries
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType

/** MahjongCraft 實體型別的集中登記點。各型別在 [register] 登記完成後才能讀取。 */
object ModEntities {
    /** 登記完成後可讀取 [mahjongSoundTimeline] 的項目。 */
    private lateinit var mahjongSoundTimelineEntry: RegisteredEntry<EntityType<MahjongSoundTimelineEntity>>

    /** 無形且可持久化的單次聲音時間線 entity type。 */
    val mahjongSoundTimeline: EntityType<MahjongSoundTimelineEntity>
        get() = mahjongSoundTimelineEntry.get()

    /** 登記完成後可讀取 [mahjongDice] 的項目。 */
    private lateinit var mahjongDiceEntry: RegisteredEntry<EntityType<MahjongDiceEntity>>

    /** 麻將骰子 entity type。 */
    val mahjongDice: EntityType<MahjongDiceEntity>
        get() = mahjongDiceEntry.get()

    /** 登記完成後可讀取 [diceRollPresentation] 的項目。 */
    private lateinit var diceRollPresentationEntry: RegisteredEntry<EntityType<DiceRollPresentationEntity>>

    /** 擲骰聚合結果面板 entity type。 */
    val diceRollPresentation: EntityType<DiceRollPresentationEntity>
        get() = diceRollPresentationEntry.get()

    /** 登記完成後可讀取 [mahjongTile] 的項目。 */
    private lateinit var mahjongTileEntry: RegisteredEntry<EntityType<MahjongTileEntity>>

    /** 麻將牌 entity type。 */
    val mahjongTile: EntityType<MahjongTileEntity>
        get() = mahjongTileEntry.get()

    /** 登記完成後可讀取 [tablePropTile] 的項目。 */
    private lateinit var tablePropTileEntry: RegisteredEntry<EntityType<TablePropTileEntity>>

    /** 公開桌面展示牌的獨立實體類型。 */
    val tablePropTile: EntityType<TablePropTileEntity>
        get() = tablePropTileEntry.get()

    /** 登記完成後可讀取 [mahjongTileSelectionConfirm] 的項目。 */
    private lateinit var mahjongTileSelectionConfirmEntry: RegisteredEntry<EntityType<MahjongTileSelectionConfirmEntity>>

    /** 多選選牌確認面板 entity type。 */
    val mahjongTileSelectionConfirm: EntityType<MahjongTileSelectionConfirmEntity>
        get() = mahjongTileSelectionConfirmEntry.get()

    /** 登記完成後可讀取 [mahjongScoringStick] 的項目。 */
    private lateinit var mahjongScoringStickEntry: RegisteredEntry<EntityType<MahjongScoringStickEntity>>

    /** 麻將點棒 entity type。 */
    val mahjongScoringStick: EntityType<MahjongScoringStickEntity>
        get() = mahjongScoringStickEntry.get()

    /** 登記完成後可讀取 [mahjongRuler] 的項目。 */
    private lateinit var mahjongRulerEntry: RegisteredEntry<EntityType<MahjongRulerEntity>>

    /** 放在方塊上的牌尺 entity type。 */
    val mahjongRuler: EntityType<MahjongRulerEntity>
        get() = mahjongRulerEntry.get()

    /** 登記完成後可讀取 [mahjongRoundInfo] 的項目。 */
    private lateinit var mahjongRoundInfoEntry: RegisteredEntry<EntityType<MahjongRoundInfoEntity>>

    /** 桌面中央局況顯示 entity type。 */
    val mahjongRoundInfo: EntityType<MahjongRoundInfoEntity>
        get() = mahjongRoundInfoEntry.get()

    /** 登記完成後可讀取 [mahjongTableStatus] 的項目。 */
    private lateinit var mahjongTableStatusEntry: RegisteredEntry<EntityType<MahjongTableStatusEntity>>

    /** 平放在桌面中央的局況面板 entity type。 */
    val mahjongTableStatus: EntityType<MahjongTableStatusEntity>
        get() = mahjongTableStatusEntry.get()

    /** 登記完成後可讀取 [mahjongPlayerInfo] 的項目。 */
    private lateinit var mahjongPlayerInfoEntry: RegisteredEntry<EntityType<MahjongPlayerInfoEntity>>

    /** 桌級玩家公開資訊 entity type。 */
    val mahjongPlayerInfo: EntityType<MahjongPlayerInfoEntity>
        get() = mahjongPlayerInfoEntry.get()

    /** 登記完成後可讀取 [mahjongLobbyInfo] 的項目。 */
    private lateinit var mahjongLobbyInfoEntry: RegisteredEntry<EntityType<MahjongLobbyInfoEntity>>

    /** 等待中遊戲提示 entity type。 */
    val mahjongLobbyInfo: EntityType<MahjongLobbyInfoEntity>
        get() = mahjongLobbyInfoEntry.get()

    /** 登記完成後可讀取 [winCelebrationEffect] 的項目。 */
    private lateinit var winCelebrationEffectEntry: RegisteredEntry<EntityType<WinCelebrationEffectEntity>>

    /** 胡牌慶祝視覺效果 entity type。 */
    val winCelebrationEffect: EntityType<WinCelebrationEffectEntity>
        get() = winCelebrationEffectEntry.get()

    /** 登記完成後可讀取 [winCelebrationShowcase] 的項目。 */
    private lateinit var winCelebrationShowcaseEntry: RegisteredEntry<EntityType<WinCelebrationShowcaseEntity>>

    /** 役種加碼共享舞台 entity type。 */
    val winCelebrationShowcase: EntityType<WinCelebrationShowcaseEntity>
        get() = winCelebrationShowcaseEntry.get()

    /** 登記完成後可讀取 [exhaustiveDrawSettlementPresentation] 的項目。 */
    private lateinit var exhaustiveDrawSettlementPresentationEntry: RegisteredEntry<EntityType<ExhaustiveDrawSettlementPresentationEntity>>

    /** 統一流局結算排行舞台 entity type。 */
    val exhaustiveDrawSettlementPresentation: EntityType<ExhaustiveDrawSettlementPresentationEntity>
        get() = exhaustiveDrawSettlementPresentationEntry.get()

    /** 登記完成後可讀取 [winSettlementPresentation] 的項目。 */
    private lateinit var winSettlementPresentationEntry: RegisteredEntry<EntityType<WinSettlementPresentationEntity>>

    /** 胡牌詳情與最終排行舞台 entity type。 */
    val winSettlementPresentation: EntityType<WinSettlementPresentationEntity>
        get() = winSettlementPresentationEntry.get()

    /** 登記完成後可讀取 [matchSettlementPresentation] 的項目。 */
    private lateinit var matchSettlementPresentationEntry: RegisteredEntry<EntityType<MatchSettlementPresentationEntity>>

    /** 終局最終排行舞台 entity type。 */
    val matchSettlementPresentation: EntityType<MatchSettlementPresentationEntity>
        get() = matchSettlementPresentationEntry.get()

    /** 登記完成後可讀取 [mahjongStoolSeat] 的項目。 */
    private lateinit var mahjongStoolSeatEntry: RegisteredEntry<EntityType<MahjongStoolSeatEntity>>

    /** 麻將凳的隱形座位 entity type。 */
    val mahjongStoolSeat: EntityType<MahjongStoolSeatEntity>
        get() = mahjongStoolSeatEntry.get()

    /** 登記完成後可讀取 [mahjongBot] 的項目。 */
    private lateinit var mahjongBotEntry: RegisteredEntry<EntityType<MahjongBotEntity>>

    /** 不寫入區塊存檔的麻將機器人。由角色生命週期恢復。 */
    val mahjongBot: EntityType<MahjongBotEntity>
        get() = mahjongBotEntry.get()

    /**
     * 登記骰子、牌張、點棒、牌尺、座位與各種呈現實體的類型。皆不自然生成。
     *
     * @param registrar 寫入登記表的方式。
     */
    fun register(registrar: ModRegistrar) {
        mahjongBotEntry = registrar.registerEntityType(
            path = "mahjong_bot",
            factory = ::MahjongBotEntity,
            width = MahjongBotEntity.WIDTH,
            height = MahjongBotEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 1,
            saveable = false,
        )
        mahjongSoundTimelineEntry = registrar.registerEntityType(
            path = "sound_timeline",
            factory = ::MahjongSoundTimelineEntity,
            width = MahjongSoundTimelineEntity.SIZE,
            height = MahjongSoundTimelineEntity.SIZE,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 1,
        )
        mahjongDiceEntry = registrar.registerEntityType(
            path = "mahjong_dice",
            factory = ::MahjongDiceEntity,
            width = MahjongDiceEntity.SIZE,
            height = MahjongDiceEntity.SIZE,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 16),
            updateInterval = 10,
        )
        diceRollPresentationEntry = registrar.registerEntityType(
            path = "dice_roll_presentation",
            factory = ::DiceRollPresentationEntity,
            width = DiceRollPresentationEntity.WIDTH,
            height = DiceRollPresentationEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 1,
        )
        mahjongTileEntry = registrar.registerEntityType(
            path = "mahjong_tile",
            factory = ::MahjongTileEntity,
            width = MahjongTileEntity.TILE_WIDTH,
            height = MahjongTileEntity.TILE_HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 16),
            updateInterval = 10,
        )
        tablePropTileEntry = registrar.registerEntityType(
            path = "table_prop_tile",
            factory = ::TablePropTileEntity,
            width = BuiltInTablePropDefinitions.FACE_UP_TILE.dimensions.depth.toFloat(),
            height = BuiltInTablePropDefinitions.FACE_UP_TILE.dimensions.height.toFloat(),
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 16),
            updateInterval = 10,
        )
        mahjongTileSelectionConfirmEntry = registrar.registerEntityType(
            path = "tile_selection_confirm",
            factory = ::MahjongTileSelectionConfirmEntity,
            width = MahjongTileSelectionConfirmEntity.WIDTH,
            height = MahjongTileSelectionConfirmEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 16),
            updateInterval = 10,
        )
        mahjongScoringStickEntry = registrar.registerEntityType(
            path = "mahjong_scoring_stick",
            factory = ::MahjongScoringStickEntity,
            width = MahjongScoringStickEntity.STICK_WIDTH,
            height = MahjongScoringStickEntity.STICK_HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 16),
            updateInterval = 10,
        )
        mahjongRulerEntry = registrar.registerEntityType(
            path = MahjongRulerColor.BASE_ITEM_PATH,
            factory = ::MahjongRulerEntity,
            width = MahjongRulerDimensions.LENGTH.toFloat(),
            height = MahjongRulerDimensions.BROAD_SIDE.toFloat(),
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 16),
            updateInterval = 10,
        )
        mahjongRoundInfoEntry = registrar.registerEntityType(
            path = "round_info",
            factory = ::MahjongRoundInfoEntity,
            width = MahjongRoundInfoEntity.WIDTH,
            height = MahjongRoundInfoEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 16),
            updateInterval = 10,
        )
        mahjongTableStatusEntry = registrar.registerEntityType(
            path = "table_status",
            factory = ::MahjongTableStatusEntity,
            width = MahjongTableStatusEntity.WIDTH,
            height = MahjongTableStatusEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 10,
        )
        mahjongPlayerInfoEntry = registrar.registerEntityType(
            path = "player_info",
            factory = ::MahjongPlayerInfoEntity,
            width = MahjongPlayerInfoEntity.WIDTH,
            height = MahjongPlayerInfoEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 10,
        )
        mahjongLobbyInfoEntry = registrar.registerEntityType(
            path = "lobby_info",
            factory = ::MahjongLobbyInfoEntity,
            width = MahjongLobbyInfoEntity.WIDTH,
            height = MahjongLobbyInfoEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 1,
        )
        winCelebrationEffectEntry = registrar.registerEntityType(
            path = "win_celebration_effect",
            factory = ::WinCelebrationEffectEntity,
            width = WinCelebrationEffectEntity.WIDTH,
            height = WinCelebrationEffectEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 16),
            updateInterval = 1,
        )
        winCelebrationShowcaseEntry = registrar.registerEntityType(
            path = "win_celebration_showcase",
            factory = ::WinCelebrationShowcaseEntity,
            width = WinCelebrationShowcaseEntity.WIDTH,
            height = WinCelebrationShowcaseEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 1,
        )
        exhaustiveDrawSettlementPresentationEntry = registrar.registerEntityType(
            path = "exhaustive_draw_settlement_presentation",
            factory = ::ExhaustiveDrawSettlementPresentationEntity,
            width = ExhaustiveDrawSettlementPresentationEntity.WIDTH,
            height = ExhaustiveDrawSettlementPresentationEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 1,
        )
        winSettlementPresentationEntry = registrar.registerEntityType(
            path = "win_settlement_presentation",
            factory = ::WinSettlementPresentationEntity,
            width = WinSettlementPresentationEntity.WIDTH,
            height = WinSettlementPresentationEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 1,
        )
        matchSettlementPresentationEntry = registrar.registerEntityType(
            path = "match_settlement_presentation",
            factory = ::MatchSettlementPresentationEntity,
            width = MatchSettlementPresentationEntity.WIDTH,
            height = MatchSettlementPresentationEntity.HEIGHT,
            trackingRangeChunks = MahjongEntityTypes.chunksCovering(blocks = 32),
            updateInterval = 1,
        )
        mahjongStoolSeatEntry = registrar.registerEntityType(
            path = "mahjong_stool_seat",
            factory = ::MahjongStoolSeatEntity,
            width = MahjongStoolSeatGeometry.SEAT_SIZE,
            height = MahjongStoolSeatGeometry.SEAT_SIZE,
            // 與原版的船相同，讓看得到乘客的玩家也看得到座位
            trackingRangeChunks = 10,
            updateInterval = 10,
        )
    }

    /**
     * 登記一種實體，各參數的意義與 [MahjongEntityTypes.create] 相同。
     *
     * @param path 實體的登記路徑。
     * @param factory 建立實體的函式。
     * @param width 碰撞箱寬度。
     * @param height 碰撞箱高度。
     * @param trackingRangeChunks 玩家在幾個區塊內會看到這個實體。
     * @param updateInterval 每幾個 tick 把位置與資料送給客戶端一次。
     * @param saveable 是否隨區塊寫入存檔。
     * @return 登記完成後可讀取實體型別的項目。
     */
    private fun <T : Entity> ModRegistrar.registerEntityType(
        path: String,
        factory: EntityType.EntityFactory<T>,
        width: Float,
        height: Float,
        trackingRangeChunks: Int,
        updateInterval: Int,
        saveable: Boolean = true,
    ): RegisteredEntry<EntityType<T>> {
        val id = resourceId(MinecraftModMetadata.MOD_ID, path)
        return register(registry = Registries.ENTITY_TYPE, id = id) {
            MahjongEntityTypes.create(
                id = id,
                factory = factory,
                width = width,
                height = height,
                trackingRangeChunks = trackingRangeChunks,
                updateInterval = updateInterval,
                saveable = saveable,
            )
        }
    }
}

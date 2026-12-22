package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.MahjongRooms
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.KEEP_ENTITY_TAG
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.SCREEN_SETTLE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.withMatchAcceleration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitMatchReturn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.overheadScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.startAutomaticOneHandMatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.autotestPollPause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.MinecraftServer
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 車萬女僕自己找到麻將桌、坐下、打完一場。沒有安裝車萬女僕時沒有要檢查的事。
 *
 * - 牌桌留一個空位，並放一張女僕坐墊。女僕使用麻將工作模式，從旁邊走過來坐下並加入房間。
 * - 換成別的工作模式時起身並離開房間。座位換成麻將凳、工作模式換回來時再加入。
 * - 與主人（本機玩家）打完一場一局戰，期間坐在分到的席位上，出牌時揮手，結束後好感度增加。
 * - 結束時（包括失敗）移除女僕與座位，房間補回 AI 並還原設定。
 */
internal object AutotestMaidStep : AutotestStep {
    override val id: String = "maid"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.SELF

    override suspend fun run(context: AutotestContext) {
        if (!GlobalContext.get().get<LoaderPlatform>().isModLoaded(MOD_ID)) {
            context.check("Nothing to check without Touhou Little Maid", passed = true)
            return
        }
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null) || tableId == null) return
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for a maid"))) return
        val original = checkNotNull(AutotestWorldServices.services().roomRepository.getRoom(tableId)).gameConfig
        val stools = mutableListOf<BlockPos>()
        try {
            if (!context.openSeat(tableId)) return
            if (!context.placeChair(tableId)) return
            if (!context.joinRoom(tableId)) return
            if (!context.leaveAndRejoin(tableId, stools)) return
            context.playMatch(tableId, original)
        } finally {
            withContext(NonCancellable) { context.cleanUp(tableId, original, stools) }
        }
    }

    /** 讓一個 AI 離開房間，空出一席。 */
    private suspend fun AutotestContext.openSeat(tableId: Uuid): Boolean {
        val states = GlobalContext.get().get<ClientMahjongStateStore>()
        val ready = waitUntil { states.roomSnapshot(tableId)?.aiPlayerIds?.isNotEmpty() == true }
        if (!check("The room has an AI player", ready)) return false
        val room = checkNotNull(states.roomSnapshot(tableId))
        MahjongChannels.roomAction.sendToServer(GlobalContext.get().get<NetworkJson>(), RoomActionDto.Kick(tableId.toString(), room.aiPlayerIds.last().toString()))
        return check("An AI player leaves a seat vacant", waitUntil { states.roomSnapshot(tableId)?.playerIds?.size == room.playerIds.size - 1 })
    }

    /**
     * 這張牌桌每一席的標準座位。
     *
     * @param tableId 牌桌識別碼。
     * @return 依席位順序的標準座位。
     */
    private suspend fun AutotestContext.seats(tableId: Uuid): List<SeatGeometry> = onServer { server ->
        AutotestWorldServices.services(server).seatingSessionFactory.prepareTable(tableId)?.requests.orEmpty().map { it.seat }
    }

    /** 在最後一席放女僕坐墊，其他席位沒有座位。 */
    private suspend fun AutotestContext.placeChair(tableId: Uuid): Boolean {
        if (!teleport(x = 0.5, y = -60.0, z = 1.5, yaw = 0f, pitch = 35f)) return false
        val seat = seats(tableId).lastOrNull()
        if (!check("The table has seats", seat != null) || seat == null) return false
        return runCheckedCommand("summon $CHAIR ${seat.x} ${seat.y} ${seat.z} {Rotation:[${seat.yaw}f,0f],Tags:[$KEEP_ENTITY_TAG]}")
    }

    /** 移除女僕坐墊，每一席都放麻將凳，並把位置加入 [stools]。 */
    private suspend fun AutotestContext.replaceChairWithStools(tableId: Uuid, stools: MutableList<BlockPos>) {
        val seats = seats(tableId)
        onServer { server ->
            val stool = BuiltInRegistries.BLOCK.get(resourceId(MinecraftModMetadata.MOD_ID, STOOL_BLOCK)).defaultBlockState()
            server.overworld().allEntities.filter { it.typeId() == CHAIR }.forEach(Entity::discard)
            seats.map { BlockPos.containing(it.x, it.y, it.z) }.forEach { position ->
                stools += position
                server.overworld().setBlockAndUpdate(position, stool)
            }
        }
    }

    /**
     * 從側面近拍坐著的女僕，看她有沒有貼著座位。
     *
     * @param name 截圖名稱。
     * @param turn 鏡頭相對女僕面向的水平角度。預設在她的左側，[QUARTER_TURN] 在她的右側。
     */
    private suspend fun AutotestContext.sideScreenshot(name: String, turn: Float = -QUARTER_TURN) {
        val (position, yaw) = onServer { server -> checkNotNull(maid(server)).let { it.position() to it.yRot } }
        val side = Vec3.directionFromRotation(0f, yaw + turn).scale(SIDE_DISTANCE)
        screenshotFrom(name, position.add(side).add(0.0, SIDE_HEIGHT, 0.0), yaw = Mth.wrapDegrees(yaw - turn), pitch = 0f)
    }

    /** 從右側近拍正在揮手的女僕，看坐姿有沒有蓋掉手臂的動作。截圖期間讓用戶端的她停在手往前揮的那一刻。 */
    private suspend fun AutotestContext.swingScreenshot() = coroutineScope {
        val hold = launch {
            while (true) {
                clientMaid()?.apply {
                    swingingArm = InteractionHand.MAIN_HAND
                    swinging = true
                    // 下一刻變成 1，是她的手往前揮得最遠的一刻；之後手會往後收。
                    swingTime = 0
                }
                autotestPollPause()
            }
        }
        try {
            sideScreenshot("swing", turn = QUARTER_TURN)
        } finally {
            hold.cancel()
        }
    }

    /** 女僕從旁邊走過來坐下，加入房間。 */
    private suspend fun AutotestContext.joinRoom(tableId: Uuid): Boolean {
        val owner = checkNotNull(client.player).uuid
        val ownerTag = listOf(owner.mostSignificantBits, owner.leastSignificantBits).flatMap { listOf((it shr Int.SIZE_BITS).toInt(), it.toInt()) }.joinToString(",")
        val spawn = AutotestTable.POSITION.offset(SPAWN_DISTANCE, 0, 0)
        val summoned = runCheckedCommand("summon $MAID ${spawn.x} ${spawn.y} ${spawn.z} {MaidTask:\"$MAHJONG_TASK\",MaidScheduleMode:\"ALL\",Owner:[I;$ownerTag],Tags:[$KEEP_ENTITY_TAG]}")
        if (!summoned || !waitForMember(tableId, "The maid walks to the table, sits down and joins the room", joined = true)) return false
        sideScreenshot("chair")
        return roomScreenshot()
    }

    /** 換成別的工作模式時離開，座位換成麻將凳並換回工作模式時再加入。放下的凳子加入 [stools]。 */
    private suspend fun AutotestContext.leaveAndRejoin(tableId: Uuid, stools: MutableList<BlockPos>): Boolean {
        if (!switchTask(IDLE_TASK)) return false
        if (!waitForMember(tableId, "The maid stands up and leaves when her work mode changes", joined = false)) return false
        replaceChairWithStools(tableId, stools)
        if (!switchTask(MAHJONG_TASK)) return false
        if (!waitForMember(tableId, "The maid joins again when her work mode changes back", joined = true)) return false
        sideScreenshot("stool")
        return true
    }

    /** 主人與女僕打完一場一局戰。 */
    private suspend fun AutotestContext.playMatch(tableId: Uuid, original: GameConfig) {
        val server = client.singleplayerServer
        if (!check("An integrated server runs the table", server != null) || server == null) return
        val before = onServer { maid(it)?.favorability() } ?: 0
        // 揮手很短，加速時可能整個落在兩次查詢之間。用戶端收到揮手時會記下是哪隻手，因此先設成
        // 副手，打完再看是不是變回主手。
        clientMaid()?.swingingArm = InteractionHand.OFF_HAND
        val played = withMatchAcceleration(server, tableId) {
            val started = startAutomaticOneHandMatch(
                tableId = tableId,
                original = original,
                beforeAutomaticPlay = { game ->
                    if (awaitWhileMatchAt("The maid sits at her seat in the match", tableId, game.matchId) { onServer(::isAtOwnSeat) }) {
                        overheadScreenshot("playing", Vec3.atBottomCenterOf(AutotestTable.POSITION))
                    }
                },
            ) ?: return@withMatchAcceleration null
            started.takeIf { awaitMatchReturn(tableId, it.matchId) }
        }
        if (!check("The match with the maid ends", played != null)) return
        val raised = waitUntil(maxServerTicks = UPDATE_TICKS) { (onServer { maid(it)?.favorability() } ?: 0) >= before + MATCH_FAVORABILITY }
        check("The maid swings her arm when she discards", clientMaid()?.swingingArm == InteractionHand.MAIN_HAND, "${clientMaid()?.swingingArm}")
        check("The maid likes her owner more after the match", raised, "before $before, after ${onServer { maid(it)?.favorability() }}")
        waitForMember(tableId, "The maid stays in the room after the match", joined = true)
        swingScreenshot()
    }

    /** 移除女僕與座位，房間補回 AI 並還原設定。 */
    private suspend fun AutotestContext.cleanUp(tableId: Uuid, original: GameConfig, stools: List<BlockPos>) {
        client.setScreen(null)
        val inRoom = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the maid step")
        onServer { server ->
            server.overworld().allEntities.filter { it.typeId() == MAID || it.typeId() == CHAIR }.forEach(Entity::discard)
            stools.forEach { server.overworld().setBlockAndUpdate(it, Blocks.AIR.defaultBlockState()) }
        }
        if (!check("The table is a room at the end of the step", inRoom)) return
        val rooms = AutotestWorldServices.services().roomRepository
        val states = GlobalContext.get().get<ClientMahjongStateStore>()
        val players = original.ruleConfig.maxPlayers
        if (rooms.getRoom(tableId)?.gameConfig != original) applyRoomSettings(tableId, original, "The room uses its original settings")
        val left = waitUntil(maxServerTicks = UPDATE_TICKS) { rooms.getRoom(tableId)?.playerIds?.size == players - 1 && states.roomSnapshot(tableId)?.playerIds?.size == players - 1 }
        if (!check("The removed maid leaves the room", left)) return
        MahjongChannels.roomAction.sendToServer(GlobalContext.get().get<NetworkJson>(), RoomActionDto.AddAi(tableId.toString()))
        check("The room is full again", waitUntil(maxServerTicks = UPDATE_TICKS) { states.roomSnapshot(tableId)?.playerIds?.size == players })
    }

    /** 打開房間畫面，拍女僕的模型預覽。 */
    private suspend fun AutotestContext.roomScreenshot(): Boolean {
        val position = AutotestTable.POSITION
        client.gameMode?.useItemOn(checkNotNull(client.player), InteractionHand.MAIN_HAND, BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false))
        if (!check("The room screen opens", waitUntil(maxServerTicks = UPDATE_TICKS) { client.screen is RoomScreen })) return false
        waitTicks(SCREEN_SETTLE_TICKS)
        screenshot("room", expectedScreen = client.screen)
        client.setScreen(null)
        return true
    }

    /** 換掉女僕的工作模式。 */
    private suspend fun AutotestContext.switchTask(task: String): Boolean = runCheckedCommand("data merge entity @e[type=$MAID,limit=1] {MaidTask:\"$task\"}")

    /** 等女僕坐著並加入房間，或起身並離開房間。 */
    private suspend fun AutotestContext.waitForMember(tableId: Uuid, name: String, joined: Boolean): Boolean {
        val passed = waitUntil(maxServerTicks = WALK_TICKS) { onServer { server -> maid(server)?.let { it.isPassenger == joined && (MahjongRooms.findMembership(it)?.tableId == tableId) == joined } == true } }
        val state = onServer { server -> maid(server)?.let { "at ${it.position()}, riding ${it.vehicle?.typeId()}, membership ${MahjongRooms.findMembership(it)}" } }
        return check(name, passed, state)
    }

    /** @return 女僕坐在自己在對局中的席位上時為 true。 */
    private fun isAtOwnSeat(server: MinecraftServer): Boolean {
        val maid = maid(server) ?: return false
        val seat = MahjongRooms.findMembership(maid)?.seat?.seat ?: return false
        return maid.isPassenger && maid.position().subtract(seat.x, seat.y, seat.z).horizontalDistance() <= SEAT_TOLERANCE
    }

    /** @return 測試用的女僕。 */
    private fun maid(server: MinecraftServer): Entity? = server.overworld().allEntities.firstOrNull { it.typeId() == MAID && it.isAlive }

    /** @return 用戶端世界中的女僕。 */
    private fun AutotestContext.clientMaid(): LivingEntity? = client.level?.entitiesForRendering()?.firstOrNull { it.typeId() == MAID } as? LivingEntity

    /** @return 女僕存檔中的好感度。 */
    private fun Entity.favorability(): Int = saveWithoutId(CompoundTag()).getInt("MaidFavorability")

    /** @return 實體類型的 ID。 */
    private fun Entity.typeId(): String = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()

    /** 車萬女僕的 mod ID。 */
    private const val MOD_ID = "touhou_little_maid"

    /** 女僕的實體類型。 */
    private const val MAID = "$MOD_ID:maid"

    /** 女僕坐墊的實體類型。 */
    private const val CHAIR = "$MOD_ID:chair"

    /** 麻將工作模式。 */
    private const val MAHJONG_TASK = "mahjongcraft:mahjong"

    /** 車萬女僕的空閒工作模式。 */
    private const val IDLE_TASK = "$MOD_ID:idle"

    /** 麻將凳的方塊。 */
    private const val STOOL_BLOCK = "wooden_mahjong_stool"

    /** 女僕離牌桌幾格出現。 */
    private const val SPAWN_DISTANCE = 6

    /** 走到牌桌並加入房間最多等多少個伺服器 tick，20 秒。 */
    private const val WALK_TICKS = 400

    /** 狀態更新最多等多少個伺服器 tick，5 秒。 */
    private const val UPDATE_TICKS = 100

    /** 座位與女僕的水平距離容許差。 */
    private const val SEAT_TOLERANCE = 0.25

    /** 打完一場增加的好感度：自己打麻將 2，與主人打完 8。 */
    private const val MATCH_FAVORABILITY = 10

    /** 四分之一圈的角度。 */
    private const val QUARTER_TURN = 90f

    /** 側面近拍的鏡頭離女僕幾格。 */
    private const val SIDE_DISTANCE = 2.0

    /** 側面近拍的鏡頭比女僕腳底高幾格。 */
    private const val SIDE_HEIGHT = 0.5

    /** 中止對局的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_maid"
}

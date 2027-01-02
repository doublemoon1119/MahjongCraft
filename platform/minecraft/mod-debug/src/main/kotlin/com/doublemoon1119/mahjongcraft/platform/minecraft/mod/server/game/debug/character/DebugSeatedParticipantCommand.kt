package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatingSessionFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.SeatAssignmentResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableInteractionReach
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.literal
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.decoration.ArmorStand
import kotlin.uuid.toKotlinUuid

/**
 * 為房主等待室建立一隻普通已入座護甲座，加入動作交給正式掃描，不直接改房間。
 *
 * @property persistence 目前等待室。
 * @property sessions 固定席位與正式座位協調器。
 * @property spawnGateway 正式實體生成入口。
 */
internal class DebugSeatedParticipantCommand(
    private val persistence: AuthoritativeStatePersistence,
    private val sessions: SeatingSessionFactory,
    private val spawnGateway: EntitySpawnGateway,
) {
    /**
     * 為呼叫者的等待室建立一隻已入座護甲座。
     *
     * @param context 指令情境。
     * @param ruleBound 是否要求只適用三麻的策略。
     * @return 建立成功時為 1，否則為 0。
     */
    private fun create(context: CommandContext<CommandSourceStack>, ruleBound: Boolean): Int {
        val source = context.source
        val player = source.playerOrException
        val room = persistence.characterSnapshot()?.authoritative?.rooms?.values?.firstOrNull { it.hostId == player.uuid.toKotlinUuid() && !it.isFull }
        if (room == null || room.playerIds.size !in 1..3) {
            source.sendFailure(Component.translatable(DebugMessageKeys.SEATED_PARTICIPANT_UNAVAILABLE))
            return 0
        }
        val seating = sessions.prepareTable(room.id) ?: return 0
        if (seating.world !== player.level() ||
            TableInteractionReach.distance(player.x, player.y, player.z, seating.location.x, seating.location.y, seating.location.z) > TableInteractionReach.SURVIVAL
        ) {
            return 0
        }
        for (request in seating.requests) {
            val actor = ArmorStand(seating.world, request.seat.x, request.seat.y, request.seat.z)
            actor.placeAt(request.seat.x, request.seat.y, request.seat.z, request.seat.yaw, 0f)
            actor.addTag(DebugSeatedParticipantAdapter.TAG)
            actor.addTag("${DebugSeatedParticipantAdapter.OWNER_TAG_PREFIX}${player.uuid.toKotlinUuid()}")
            if (ruleBound) actor.addTag(DebugSeatedParticipantAdapter.RULE_BOUND_TAG)
            if (!seating.canSeat(actor, request)) continue
            if (!spawnGateway.spawn(seating.world, actor, DebugSeatedParticipantAdapter.ID, room.id)) return 0
            if (seating.assign(actor, request) != SeatAssignmentResult.SEATED) {
                actor.discard()
                source.sendFailure(Component.translatable(DebugMessageKeys.SEATED_PARTICIPANT_UNAVAILABLE))
                return 0
            }
            source.sendSuccess({ Component.translatable(DebugMessageKeys.SEATED_PARTICIPANT_CREATED) }, false)
            return 1
        }
        source.sendFailure(Component.translatable(DebugMessageKeys.SEATED_PARTICIPANT_UNAVAILABLE))
        return 0
    }

    /** 程序常駐的指令子樹。 */
    companion object {
        /**
         * 建立掛在既有 development-only、op 限定根節點下的最小驗證指令。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @return `seated_participant` 指令節點，加上 `rule_bound` 時護甲座要求只適用三麻的策略。
         */
        fun build(commands: WorldCommands<DebugSeatedParticipantCommand>): LiteralArgumentBuilder<CommandSourceStack> = literal("seated_participant")
            .executes { context -> commands.execute(context.source) { it.create(context, ruleBound = false) } }
            .then(literal("rule_bound").executes { context -> commands.execute(context.source) { it.create(context, ruleBound = true) } })
    }
}

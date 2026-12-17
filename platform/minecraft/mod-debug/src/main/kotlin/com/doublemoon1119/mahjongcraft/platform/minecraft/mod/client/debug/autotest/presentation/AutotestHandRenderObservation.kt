package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRenderFrames
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldPassObserver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.HandTileRenderProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.HandTileRenderProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.SeatedHandFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import net.minecraft.client.Minecraft
import java.util.UUID
import kotlin.uuid.Uuid

/**
 * 把 [AutotestHandRenderRecorder] 接到用戶端：登記成手牌繪製的探針與世界繪製的觀察，世界繪製開始時查好要觀察的牌的情況。
 * 只在用戶端主執行緒使用；[close] 之後不再收到任何通知。
 *
 * @property client 用戶端。
 * @property controller 本人手牌的擺放，提供擺放幀號與本機手牌布局。
 * @property probes 登記探針的地方。
 * @property recorder 判斷結果的記錄。
 */
internal class AutotestHandRenderObservation(
    private val client: Minecraft,
    private val controller: ClientHandTileLayoutController,
    private val probes: HandTileRenderProbes,
    val recorder: AutotestHandRenderRecorder,
) : HandTileRenderProbe,
    AutotestWorldPassObserver,
    AutoCloseable {
    /** 要觀察的牌。還沒綁定時為空。 */
    private var expected: Set<UUID> = emptySet()

    init {
        probes.register(this)
        AutotestRenderFrames.observer = this
    }

    /**
     * 綁定要觀察的牌、換上的開局、目前的世界與鏡頭，見 [AutotestHandRenderRecorder.bind]。
     *
     * @param entityIds 要觀察的牌實體的 UUID。
     * @param matchId 換上的場次。
     * @param openingGeneration 換上的開局世代。
     */
    fun bind(entityIds: Set<UUID>, matchId: Uuid, openingGeneration: Long) {
        recorder.bind(
            expected = entityIds,
            matchId = matchId,
            openingGeneration = openingGeneration,
            world = checkNotNull(client.level) { "No client level to observe" },
            camera = checkNotNull(client.cameraEntity) { "No camera entity to observe from" },
        )
        expected = entityIds
    }

    override fun layoutSampled(layoutFrame: Long, seated: SeatedHandFrame?) {
        recorder.layoutSampled(
            layoutFrame = layoutFrame,
            seated = seated?.let {
                AutotestSeatedProvenance(
                    tableId = it.tableId,
                    matchId = it.matchId,
                    openingGeneration = it.openingGeneration,
                    timelineMatchId = it.sample.timelineMatchId,
                    timelineOpeningGeneration = it.sample.timelineOpeningGeneration,
                )
            },
        )
    }

    override fun handOrderResetApplied(layoutFrame: Long, tableId: Uuid, matchId: Uuid, openingGeneration: Long) {
        recorder.resetApplied(layoutFrame, tableId, matchId, openingGeneration)
    }

    override fun tileSubmitted(layoutFrame: Long, entityId: UUID, handLayoutOverride: Boolean, animating: Boolean, shadowPass: Boolean) {
        recorder.tileSubmitted(layoutFrame, entityId, handLayoutOverride, animating, shadowPass)
    }

    override fun passStarted() {
        val level = client.level
        val tiles = if (expected.isEmpty() || level == null) {
            emptyMap()
        } else {
            val found = level.entitiesForRendering().filterIsInstance<MahjongTileEntity>().filter { it.uuid in expected }.associateBy { it.uuid }
            expected.associateWith { id ->
                val tile = found[id]?.takeIf { !it.isRemoved }
                AutotestTileAtPassStart(
                    present = tile != null,
                    invisible = tile?.isInvisible == true,
                    animating = tile?.animating == true,
                    handLayoutOverride = tile?.let(controller::display) != null,
                )
            }
        }
        recorder.passStarted(layoutFrame = controller.layoutFrame, world = level, camera = client.cameraEntity, tiles = tiles)
    }

    override fun passFinished() {
        recorder.passFinished(layoutFrame = controller.layoutFrame, world = client.level, camera = client.cameraEntity)
    }

    /** 取消登記。 */
    override fun close() {
        probes.unregister(this)
        if (AutotestRenderFrames.observer === this) AutotestRenderFrames.observer = null
    }
}

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongStoolBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.dimensionId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatGeometry
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity

/**
 * 將固定席位上的內建麻將凳轉換成通用座位目標。
 *
 * - 只檢查請求指定的方塊位置，不搜尋附近的其他凳子。
 * - 實際入座由該世界所屬存檔的 [MahjongStoolSeatService] 執行；這個 provider 整個遊戲程序共用，每次解析時才查找服務。
 * - 沒有開啟中的存檔時沒有目標。
 *
 * @property seatLookup 以伺服器世界找出所屬存檔的入座服務。
 */
class MahjongStoolSeatProvider(
    private val seatLookup: StoolSeatServiceLookup,
) : SeatProvider<ServerLevel, Entity> {
    /**
     * 解析固定席位上的內建麻將凳。
     *
     * @param world 要查詢的伺服器世界。
     * @param request 固定席位的請求與幾何資料。
     * @return 位置已載入且確實為麻將凳、也查得到乘坐服務時的單一目標；其他情況（例如維度不符、沒有開啟中的存檔）為空列表。
     */
    override fun resolve(world: ServerLevel, request: SeatRequest): List<SeatTarget<ServerLevel, Entity>> {
        if (request.dimensionId != world.dimensionId) return emptyList()
        val stoolPos = BlockPos.containing(
            request.seat.x,
            request.seat.y,
            request.seat.z,
        )
        if (!world.chunkSource.hasChunk(stoolPos.x shr 4, stoolPos.z shr 4)) return emptyList()
        if (world.getBlockState(stoolPos).block !is MahjongStoolBlock) return emptyList()
        val seatService = seatLookup.find(world) ?: return emptyList()
        return listOf(
            element = MahjongStoolSeatTarget(
                world = world,
                stoolPos = stoolPos,
                request = request,
                seatService = seatService,
            ),
        )
    }
}

/**
 * 一張固定位置麻將凳的原生座位目標。
 *
 * @property world 座位所在的伺服器世界。
 * @property stoolPos 座位凳子的方塊位置。
 * @property request 固定席位要求的幾何資料。
 * @property seatService 執行實際乘坐操作的服務。解析時取得，只在同一次座位操作中使用。
 */
private class MahjongStoolSeatTarget(
    private val world: ServerLevel,
    private val stoolPos: BlockPos,
    private val request: SeatRequest,
    private val seatService: MahjongStoolSeatService,
) : SeatTarget<ServerLevel, Entity> {
    /** 以維度、方塊座標與單一子座位識別這張凳子。 */
    override val identity: SeatIdentity = SeatIdentity(
        dimensionId = world.dimensionId,
        kind = BLOCK_KIND,
        key = "${stoolPos.x},${stoolPos.y},${stoolPos.z}",
        slot = MAIN_SLOT,
    )

    /**
     * 回報凳面中心與固定席位要求的面向。
     *
     * @param world 要查詢的伺服器世界。
     * @param rider 預計乘坐的實體。
     * @return 凳子目前的乘坐幾何。
     */
    override fun geometry(world: ServerLevel, rider: Entity): SeatGeometry {
        if (world !== this.world || !world.chunkSource.hasChunk(stoolPos.x shr 4, stoolPos.z shr 4)) {
            return SeatGeometry(
                x = request.seat.x,
                y = request.seat.y,
                z = request.seat.z,
                yaw = request.seat.yaw,
            )
        }
        val stool = world.getBlockState(stoolPos).block as? MahjongStoolBlock
            ?: return SeatGeometry(
                x = stoolPos.x + HALF_BLOCK,
                y = stoolPos.y.toDouble(),
                z = stoolPos.z + HALF_BLOCK,
                yaw = request.seat.yaw,
            )
        val seatTopY = stoolPos.y + stool.design.seatHeight
        val seatY = MahjongStoolSeatGeometry.seatY(seatTopY)
        return SeatGeometry(
            x = stoolPos.x + HALF_BLOCK,
            // 已坐著時使用座位記下的高度，與實際位置一致。
            y = (rider.vehicle as? MahjongStoolSeatEntity)?.takeIf { it.blockPosition() == stoolPos }?.passengerFeetY() ?: seatService.passengerFeetY(rider, seatY),
            z = stoolPos.z + HALF_BLOCK,
            yaw = request.seat.yaw,
        )
    }

    /**
     * 檢查凳子目前是否能由 [rider] 乘坐。
     *
     * @param world 要查詢的伺服器世界。
     * @param rider 預計乘坐的實體。
     * @return 目前的座位狀態。
     */
    override fun inspect(world: ServerLevel, rider: Entity): SeatState {
        if (world !== this.world || !world.chunkSource.hasChunk(stoolPos.x shr 4, stoolPos.z shr 4)) {
            return SeatState.INVALID
        }
        if (world.getBlockState(stoolPos).block !is MahjongStoolBlock) return SeatState.INVALID
        val ownSeat = rider.vehicle as? MahjongStoolSeatEntity
        if (ownSeat != null && ownSeat.level() === world && ownSeat.blockPosition() == stoolPos) return SeatState.SEATED
        if (SeatSupportCleanup.isOccupied(MahjongStoolSeatEntity.seatsAt(world, stoolPos), Entity::isVehicle)) return SeatState.OCCUPIED
        if (rider.isPassenger) return SeatState.UNSUPPORTED
        return if (seatService.canSit(
                world = world,
                stoolPos = stoolPos,
                entity = rider,
            )
        ) {
            SeatState.AVAILABLE
        } else {
            SeatState.BLOCKED
        }
    }

    /**
     * 在執行前重新檢查並嘗試讓 [rider] 乘坐凳子。
     *
     * @param world 要執行入座的伺服器世界。
     * @param rider 要乘坐凳子的實體。
     * @return 入座後的座位狀態。服務拒絕時不留下自有座位實體。
     */
    override fun trySit(world: ServerLevel, rider: Entity): SeatState {
        val current = inspect(world, rider)
        if (current != SeatState.AVAILABLE) return current
        return if (seatService.sit(
                world = world,
                stoolPos = stoolPos,
                entity = rider,
                seatYaw = request.seat.yaw,
            )
        ) {
            SeatState.SEATED
        } else {
            SeatState.FAILED
        }
    }

    /** 此 provider 使用的內建方塊座位種類。 */
    private companion object {
        /** 方塊座位的識別種類。 */
        const val BLOCK_KIND: String = "minecraft:block"

        /** 麻將凳唯一的子座位名稱。 */
        const val MAIN_SLOT: String = "main"

        /** 方塊中心的水平偏移。 */
        const val HALF_BLOCK: Double = 0.5
    }
}

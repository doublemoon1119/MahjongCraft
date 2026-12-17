package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.RegisteredSeatProvider
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity

/**
 * 擴充登記原生座位 provider 時取得的登記介面。
 *
 * 擴充只能登記與查看登記狀態。凍結與取得 provider 由 MahjongCraft 在擴充初始化完成後進行。
 */
interface SeatProviderRegistrar {
    /** 目前已登記的 provider 識別碼快照。 */
    val registrationKeys: Set<String>

    /** registry 是否已凍結。 */
    val isFrozen: Boolean

    /**
     * 登記一個座位 provider。
     *
     * @param definition 包含命名空間識別碼、解析能力與優先序的完整描述。
     */
    fun register(
        definition: RegisteredSeatProvider<ServerLevel, Entity>,
    )
}

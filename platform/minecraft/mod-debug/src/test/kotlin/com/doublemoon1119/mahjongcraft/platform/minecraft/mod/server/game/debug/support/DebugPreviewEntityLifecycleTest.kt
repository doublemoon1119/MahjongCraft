package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import sun.misc.Unsafe
import kotlin.test.Test
import kotlin.test.assertFalse

/** 驗證登記到除錯預覽清除排程的 entity 一律排除在區塊保存之外。 */
class DebugPreviewEntityLifecycleTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** JDK 內部用來略過建構子配置物件的工具。 */
    private val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe

    /** 預覽用的牌、骰子本體與擲骰舞台登記後都不再隨區塊保存。 */
    @Test
    fun `scheduled preview entities are excluded from saving`() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        val entities = listOf(MahjongTileEntity::class.java, MahjongDiceEntity::class.java, DiceRollPresentationEntity::class.java)
            .map { type -> unsafe.allocateInstance(type) as Entity }

        DebugPreviewEntityLifecycle().schedule(world = unsafe.allocateInstance(ServerLevel::class.java) as ServerLevel, endGameTime = 0L, entities = entities)

        entities.forEach { entity -> assertFalse(entity.shouldBeSaved(), "${entity.javaClass.simpleName} would still be saved") }
    }
}

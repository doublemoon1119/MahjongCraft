package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.github.tartaricacid.touhoulittlemaid.api.ILittleMaid
import com.github.tartaricacid.touhoulittlemaid.api.LittleMaidExtension
import com.github.tartaricacid.touhoulittlemaid.api.entity.ai.IExtraMaidBrain
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.ExtraMaidBrainManager
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager
import com.mojang.datafixers.util.Pair
import net.minecraft.world.entity.ai.behavior.BehaviorControl

/** 車萬女僕依標註找到並建立的擴充入口，登記麻將工作模式與入座行為。 */
@LittleMaidExtension
class MahjongLittleMaidExtension : ILittleMaid {
    override fun addMaidTask(manager: TaskManager) {
        if (TouhouLittleMaidIntegration.isActive) TouhouLittleMaidIntegration.calls.call(Unit) { manager.add(MahjongMaidTask()) }
    }

    override fun addExtraMaidBrain(manager: ExtraMaidBrainManager) {
        if (TouhouLittleMaidIntegration.isActive) TouhouLittleMaidIntegration.calls.call(Unit) { manager.addExtraMaidBrain(MahjongMaidBrain) }
    }

    /** 每隻女僕各自建立入座行為。離座要在任何時段都能發生，因此不放在工作模式的行為中。 */
    private object MahjongMaidBrain : IExtraMaidBrain {
        /** 行為的優先順序，在跟隨主人之後。 */
        private const val PRIORITY = 5

        override fun getCoreBehaviors(): List<Pair<Int, BehaviorControl<in EntityMaid>>> = listOf(Pair.of(PRIORITY, MahjongSeatBehavior()))
    }
}

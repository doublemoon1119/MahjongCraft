package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

/** 帶有額外條件的進度判定。原版在不同版本把這些型別放在不同的套件。 */
typealias ContextAwarePredicate = net.minecraft.advancements.critereon.ContextAwarePredicate

/** 對實體的判定。 */
typealias EntityPredicate = net.minecraft.advancements.critereon.EntityPredicate

/** 以玩家為對象的進度觸發器。 */
typealias SimpleCriterionTrigger<T> = net.minecraft.advancements.critereon.SimpleCriterionTrigger<T>

/** [SimpleCriterionTrigger] 的一組條件。 */
typealias SimpleCriterionInstance = net.minecraft.advancements.critereon.SimpleCriterionTrigger.SimpleInstance

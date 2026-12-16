package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.entity.PersistentEntitySectionManager

/**
 * 伺服器世界的實體區段管理。原版沒有公開取得的方法，依型別取得欄位，不依賴欄位名稱。
 *
 * @param level 伺服器世界。
 * @return 實體區段管理。
 */
@Suppress("UNCHECKED_CAST")
internal fun entitySectionManager(level: ServerLevel): PersistentEntitySectionManager<Entity> = ServerLevel::class.java.declaredFields
    .single { field -> PersistentEntitySectionManager::class.java.isAssignableFrom(field.type) }
    .apply { isAccessible = true }
    .get(level) as PersistentEntitySectionManager<Entity>

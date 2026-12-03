package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import org.koin.core.Koin
import org.koin.core.annotation.KoinInternalApi
import kotlin.reflect.KClass

/**
 * 判斷 Koin 是否已建立某個型別的單例。用來確認程序常駐的組裝沒有提早建立每次開啟存檔才需要的服務。
 *
 * @receiver 要檢查的 Koin 容器。
 * @param type 單例的主要型別。
 * @return 已建立時為 true。
 */
@OptIn(KoinInternalApi::class)
internal fun Koin.isSingletonCreated(type: KClass<*>): Boolean = instanceRegistry.instances.values
    .filter { it.beanDefinition.primaryType == type }
    .any { it.isCreated() }

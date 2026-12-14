package com.doublemoon1119.mahjongcraft.platform.minecraft.di

import com.doublemoon1119.mahjongcraft.flow.persistence.format.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.flow.persistence.format.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.flow.persistence.format.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.flow.persistence.format.state.TableStateSnapshotPersistenceCodec
import com.doublemoon1119.mahjongcraft.logic.component.internal.AuthoritativeComponentValidator
import com.doublemoon1119.mahjongcraft.logic.component.internal.AuthoritativeComponentValidatorImpl
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

/**
 * 平台為 `:mahjong-flow-persistence-format` 組裝的 registry 與 codec Koin 定義。
 *
 * - [PersistenceRegistries] 聚合多個 registry，以 [emptyPersistenceRegistries] 建立空白內容，交給 extension 登記。
 * - [AuthoritativeStatePersistenceCodec] 與正式對局寫入共用組件驗證。
 * - 略過歷史事件的回報由平台提供，遷移註冊表使用建構子的內建預設值。
 * - [TableStateSnapshotPersistenceCodec] 使用同一份 registry，保存單獨一份桌況。
 */
val persistenceFormatModule = module {
    single<PersistenceRegistries> { emptyPersistenceRegistries() }
    single<AuthoritativeComponentValidatorImpl>() bind AuthoritativeComponentValidator::class
    single { AuthoritativeStatePersistenceCodec(registries = get(), componentValidator = get(), skippedHistoryEventReporter = get()) }
    single { TableStateSnapshotPersistenceCodec(registries = get()) }
}

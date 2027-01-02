package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.server.Services
import net.minecraft.server.players.NameAndId
import net.minecraft.server.players.UserNameToIdResolver
import java.util.Optional
import java.util.UUID

/** @return 不連線、也沒有任何玩家名稱紀錄的伺服器外部服務。 */
internal fun emptyServerServices(): Services = Services::class.java.declaredConstructors.single().newInstance(null, null, null, NoKnownNames, null) as Services

/** 沒有任何玩家名稱紀錄。 */
private object NoKnownNames : UserNameToIdResolver {
    override fun add(nameAndId: NameAndId) = Unit

    override fun get(name: String): Optional<NameAndId> = Optional.empty()

    override fun get(id: UUID): Optional<NameAndId> = Optional.empty()

    override fun resolveOfflineUsers(value: Boolean) = Unit

    override fun save() = Unit
}

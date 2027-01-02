package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla;

import net.minecraft.server.MinecraftServer;

/** 除錯模組的 mixin 加在伺服器刻速管理器上的存取。 */
public interface DebugServerTickRateManagerAccess {
    /** @return 這個管理器所屬的伺服器。 */
    MinecraftServer mahjongcraft$server();
}

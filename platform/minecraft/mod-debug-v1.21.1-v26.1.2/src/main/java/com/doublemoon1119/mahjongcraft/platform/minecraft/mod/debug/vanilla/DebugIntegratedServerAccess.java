package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla;

/** 除錯模組的 mixin 加在整合伺服器上的存取。 */
public interface DebugIntegratedServerAccess {
    /** @return 整合伺服器是否暫停（本機玩家開著暫停畫面等）。需要在伺服器主執行緒上呼叫。 */
    boolean mahjongcraft$paused();
}

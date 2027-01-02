package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 玩家一放進玩家清單就通知自動測試的刻速租約（見 {@link AutotestTickRateOwners#playerAdmitted}）。 */
@Mixin(PlayerList.class)
public abstract class PlayerListAdmissionMixin {
    /** 所屬的伺服器。 */
    @Shadow
    @Final
    private MinecraftServer server;

    /** 放進玩家清單之後。 */
    @Inject(
        method = "placeNewPlayer(Lnet/minecraft/network/Connection;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/network/CommonListenerCookie;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z", shift = At.Shift.AFTER),
        require = 1,
        allow = 1
    )
    private void mahjongcraft$afterPlayerInserted(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
        AutotestTickRateOwners.playerAdmitted(server, connection);
    }
}

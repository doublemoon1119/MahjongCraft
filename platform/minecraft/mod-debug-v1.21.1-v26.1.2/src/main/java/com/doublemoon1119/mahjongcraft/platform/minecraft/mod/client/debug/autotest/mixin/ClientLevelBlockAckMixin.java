package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.breaking.AutotestBlockAcks;
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugClientLevelAccess;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 用戶端世界的方塊預測：讀目前的預測序號，記下已套用的確認序號（見 {@link AutotestBlockAcks}）。 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelBlockAckMixin implements DebugClientLevelAccess {
    /** 方塊預測。 */
    @Shadow
    @Final
    private BlockStatePredictionHandler blockStatePredictionHandler;

    @Override
    public int mahjongcraft$predictionSequence() {
        return blockStatePredictionHandler.currentSequence();
    }

    /** 確認套用完：到這個序號為止的預測都已結束。 */
    @Inject(method = "handleBlockChangedAck(I)V", at = @At("TAIL"), require = 1, allow = 1)
    private void mahjongcraft$onBlockChangedAck(int sequence, CallbackInfo ci) {
        AutotestBlockAcks.onAcknowledged(this, sequence);
    }
}

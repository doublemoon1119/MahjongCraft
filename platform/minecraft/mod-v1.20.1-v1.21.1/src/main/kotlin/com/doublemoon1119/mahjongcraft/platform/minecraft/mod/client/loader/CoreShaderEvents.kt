package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.renderer.ShaderInstance

/** 載入器提供的核心著色器登記。這些版本的核心著色器要隨資源重新載入建立。 */
interface CoreShaderEvents {
    /**
     * 登記一個自訂核心著色器。每次用戶端資源重新載入、原版重新建立著色器時都會重新建立並交給 [onLoaded]。
     *
     * 著色器設定檔位於 `assets/<命名空間>/shaders/core/<路徑>.json`，其中的頂點與片段程式可以用帶命名空間的名稱指定。
     *
     * @param id 著色器的識別碼。
     * @param format 著色器接收的頂點格式。
     * @param onLoaded 收到建立好的著色器。
     */
    fun onRegisterCoreShader(id: Identifier, format: VertexFormat, onLoaded: (ShaderInstance) -> Unit)
}

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.showcase

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterClientStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSyncSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.nearestDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.Direction
import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid

/**
 * 宣傳圖裡麻將機器人的固定外觀。只改用戶端看到的樣子，伺服器與牌局不變。
 *
 * - 遊戲中機器人的牌面每一場隨機決定，這裡依座位固定，每次拍到的外觀相同。
 * - 世界中的機器人、玩家名牌上的頭像與回放中的機器人使用同一組牌面。
 *
 * @property characters 用戶端的角色外觀，名牌頭像與回放由此取得牌面。
 */
internal class ShowcaseRobots(private val characters: AiCharacterClientStateStore) {
    /**
     * 固定世界中的機器人與名牌頭像的牌面。機器人在換場時會重新出現，所以每個用戶端 tick 都要套用。
     *
     * @param level 用戶端世界。
     * @param center 牌桌底部的中心。
     * @param rightHand [seatId] 右手邊的方向。
     * @param seatId 以哪一位玩家的座位為準，通常是本機玩家，旁觀時是被旁觀的玩家。
     */
    fun dress(level: ClientLevel, center: Vec3, rightHand: Direction, seatId: Uuid) {
        val entities = level.entitiesForRendering().toList()
        entities.filterIsInstance<MahjongBotEntity>().forEach { robot ->
            val right = (robot.x - center.x) * rightHand.stepX + (robot.z - center.z) * rightHand.stepZ
            robot.faceAssetKey = when {
                right > SIDE_MIN_DISTANCE -> RIGHT_FACE
                right < -SIDE_MIN_DISTANCE -> THIRD_FACE
                else -> ACROSS_FACE
            }
        }
        entities.filterIsInstance<MahjongPlayerInfoEntity>().forEach { dressPortraits(it, seatId) }
    }

    /**
     * 只有一位真人的對局中，真人的座位在牌桌的哪一側，也就是沒有機器人坐著的那一側。
     *
     * 旁觀時真人不一定站在自己的座位上，所以不看真人的位置。
     *
     * @param level 用戶端世界。
     * @param center 牌桌底部的中心。
     * @return 從牌桌中心指向座位的方向。機器人還沒全部出現時為 null。
     */
    fun emptySide(level: ClientLevel, center: Vec3): Direction? {
        val taken = level.entitiesForRendering().filterIsInstance<MahjongBotEntity>().mapTo(mutableSetOf()) { robot ->
            nearestDirection(robot.x - center.x, 0.0, robot.z - center.z)
        }
        return Direction.Plane.HORIZONTAL.filterNot(taken::contains).singleOrNull()
    }

    /**
     * 固定一張牌桌名牌頭像的牌面。
     *
     * @param info 牌桌的玩家資訊。
     * @param seatId 以哪一位玩家的座位為準。
     */
    private fun dressPortraits(info: MahjongPlayerInfoEntity, seatId: Uuid) {
        val tableId = info.managedTableId ?: return
        val current = characters.find(tableId) ?: return
        val players = info.players
        val own = players.firstOrNull { it.playerId == seatId }?.seatIndex ?: return
        val faces = players.filter { it.isAi }.associate { it.playerId to FACES_BY_TURN[Math.floorMod(it.seatIndex - own, players.size) - 1] }
        val dressed = current.players.mapValues { (playerId, snapshot) -> faces[playerId]?.let { snapshot.withFace(it) } ?: snapshot }
        if (dressed == current.players) return
        // 先移除再套用同一個版本，之後伺服器送來的更新版本仍會被接受。
        characters.remove(tableId)
        characters.apply(
            snapshot = AiCharacterSyncSnapshot(
                sessionId = current.sessionId,
                revision = current.revision,
                tableId = tableId,
                isAvailable = current.isAvailable,
                catalogue = current.catalogue,
                players = dressed,
                matchId = current.matchId,
                excludedPlayers = current.excludedPlayers,
                worldEntityIds = current.worldEntityIds,
            ),
        )
    }

    /**
     * 固定一場牌譜中全部機器人的牌面，要在開啟回放之前呼叫。
     *
     * @param matchId 牌譜的對局。
     * @param playerIds 牌譜的全部參與者，依座位順序。
     * @param people 其中的真人，保留自己的外觀。
     * @param ownIndex 從第幾位參與者的座位看，牌面與對局時相同。
     */
    fun dressHistory(matchId: Uuid, playerIds: List<Uuid>, people: Set<Uuid>, ownIndex: Int) {
        val faces = playerIds.withIndex().filter { it.value !in people }.associate { (index, playerId) ->
            playerId to AiCharacterSnapshot(BuiltInAiCharacters.TILE_MASCOT_ID, BuiltInAiCharacters.TILE_MASCOT).withFace(FACES_BY_TURN[Math.floorMod(index - ownIndex, playerIds.size) - 1])
        }
        characters.rememberHistory(matchId, faces)
    }

    /**
     * 換成指定牌面的外觀。
     *
     * @param assetKey 牌面素材識別鍵。
     * @return 只有牌面不同的外觀。
     */
    private fun AiCharacterSnapshot.withFace(assetKey: String): AiCharacterSnapshot {
        val original = definition ?: BuiltInAiCharacters.TILE_MASCOT
        return copy(
            characterId = original.id,
            definition = AiCharacterDefinition(
                id = original.id,
                nameKey = original.nameKey,
                face = AiCharacterFace.Tile(assetKey),
                worldCapabilityId = original.worldCapabilityId,
                preview = original.preview,
            ),
        )
    }

    private companion object {
        /** 對家機器人的牌面：一索。 */
        const val ACROSS_FACE = "s1"

        /** 右手邊機器人的牌面：一筒。 */
        const val RIGHT_FACE = "p1"

        /** 左手邊機器人的牌面：發。只用在牌譜回放與旁觀，自己對局時左手邊坐的是玩家。 */
        const val THIRD_FACE = "green_dragon"

        /** 依出牌順序的牌面：下家在右手邊，然後是對家。第三個只用在牌譜回放與旁觀。 */
        val FACES_BY_TURN = listOf(RIGHT_FACE, ACROSS_FACE, THIRD_FACE)

        /** 往右或往左離牌桌中心超過幾格，才算坐在那一邊。 */
        const val SIDE_MIN_DISTANCE = 1.5
    }
}

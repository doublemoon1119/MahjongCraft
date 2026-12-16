package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 已載入實體的登記與待判斷的工作。 */
class LoadedEntityRechecksTest {
    /** 測試用的實體：所屬場地可以改，判斷時記錄並可移除自己。 */
    private class FakeEntity(var venue: Uuid?, val name: String) {
        var removed = false
        override fun toString(): String = name
    }

    private val checked = mutableListOf<String>()
    private val failed = mutableListOf<String>()
    private var onCheck: (FakeEntity) -> Unit = {}
    private val rechecks = LoadedEntityRechecks<FakeEntity>(
        venueOf = { it.venue },
        isRemoved = { it.removed },
        recheck = {
            checked += it.name
            onCheck(it)
        },
        onFailure = { entity, _ -> failed += entity.name },
    )
    private val venue = Uuid.random()
    private val otherVenue = Uuid.random()

    /** 單一實體只判斷那一個；沒有登記的不排。執行後清空。 */
    @Test
    fun `a marked entity is checked once and unregistered ones are not marked`() {
        val a = FakeEntity(venue, "a").also(rechecks::register)
        FakeEntity(venue, "b").also(rechecks::register)
        val stray = FakeEntity(venue, "stray")

        rechecks.markEntity(a)
        rechecks.markEntity(stray)
        rechecks.run()
        rechecks.run()

        assertEquals(listOf("a"), checked)
    }

    /** 場地以判斷當下實體的所屬場地比對；同時排定的單一實體也一起判斷，各判斷一次。 */
    @Test
    fun `a marked venue checks its entities by their current venue`() {
        val a = FakeEntity(otherVenue, "a").also(rechecks::register)
        FakeEntity(otherVenue, "b").also(rechecks::register)
        val c = FakeEntity(otherVenue, "c").also(rechecks::register)

        a.venue = venue
        rechecks.markVenues(setOf(venue))
        rechecks.markEntity(c)
        rechecks.markEntity(a)
        rechecks.run()

        assertEquals(setOf("a", "c"), checked.toSet())
        assertEquals(2, checked.size)
    }

    /** 全部判斷時涵蓋所有登記中的實體，包括場地未指派的。 */
    @Test
    fun `marking all checks every registered entity`() {
        listOf(FakeEntity(venue, "a"), FakeEntity(null, "b"), FakeEntity(otherVenue, "c")).forEach(rechecks::register)

        rechecks.markAll()
        rechecks.run()

        assertEquals(setOf("a", "b", "c"), checked.toSet())
    }

    /** 判斷途中移除了自己（同步移除登記）不影響其他實體；已移出世界的不判斷。 */
    @Test
    fun `entities removed during or before the run are handled`() {
        val a = FakeEntity(venue, "a").also(rechecks::register)
        val b = FakeEntity(venue, "b").also(rechecks::register)
        FakeEntity(venue, "c").also(rechecks::register).removed = true
        onCheck = { entity ->
            entity.removed = true
            rechecks.unregister(entity)
        }

        rechecks.markVenues(setOf(venue))
        rechecks.run()

        assertEquals(setOf("a", "b"), checked.toSet())
        assertEquals(1, rechecks.size)
        assertEquals(true, a.removed && b.removed)
    }

    /** 以實例為準：移除舊實例的登記不影響另一個實例。 */
    @Test
    fun `unregistering keeps other instances`() {
        val old = FakeEntity(venue, "old").also(rechecks::register)
        FakeEntity(venue, "new").also(rechecks::register)

        rechecks.unregister(old)
        rechecks.markAll()
        rechecks.run()

        assertEquals(listOf("new"), checked)
    }

    /** 加入通知在實體已移出世界之後才到時不登記，不會留住它。 */
    @Test
    fun `an entity already removed is not registered`() {
        val late = FakeEntity(venue, "late").apply { removed = true }

        rechecks.register(late)
        rechecks.markAll()
        rechecks.run()

        assertEquals(0, rechecks.size)
        assertEquals(emptyList(), checked)
    }

    /** 立即判斷一個場地只判斷目前屬於它的實體；其他場地與全部判斷的待判斷工作留到之後的 [LoadedEntityRechecks.run]。 */
    @Test
    fun `an immediate venue check leaves other pending work queued`() {
        FakeEntity(venue, "a").also(rechecks::register)
        val b = FakeEntity(otherVenue, "b").also(rechecks::register)
        rechecks.markEntity(b)
        rechecks.markVenues(setOf(otherVenue))

        rechecks.runVenue(venue)
        assertEquals(listOf("a"), checked)

        rechecks.run()
        assertEquals(listOf("a", "b"), checked)

        rechecks.markAll()
        rechecks.runVenue(otherVenue)
        assertEquals(listOf("a", "b", "b"), checked)
        rechecks.run()
        assertEquals(setOf("a", "b"), checked.drop(3).toSet())
    }

    /** 一個實體判斷失敗交給失敗回呼，之後的實體照常判斷；立即判斷場地時也一樣。 */
    @Test
    fun `a failing entity does not stop the others`() {
        listOf(FakeEntity(venue, "a"), FakeEntity(venue, "bad"), FakeEntity(venue, "c")).forEach(rechecks::register)
        onCheck = { entity -> check(entity.name != "bad") { "recheck failed" } }

        rechecks.markAll()
        rechecks.run()
        assertEquals(setOf("a", "bad", "c"), checked.toSet())
        assertEquals(listOf("bad"), failed)

        checked.clear()
        rechecks.runVenue(venue)
        assertEquals(setOf("a", "bad", "c"), checked.toSet())
        assertEquals(listOf("bad", "bad"), failed)
    }
}

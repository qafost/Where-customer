package com.razmera.locator

import com.razmera.locator.data.Payload
import com.razmera.locator.data.SyncClient
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Properties

class SyncTest {
    /**
     * Live read of a real store document. It needs a store code, which is a key to
     * real customer data and never lives in the repo: put code/names/containers/sample
     * in keys/live-test.properties (or point LIVE_TEST_PROPS at your own file).
     * Without that file the test is skipped, not failed.
     */
    private fun liveProps(): Properties? {
        val f = File(System.getenv("LIVE_TEST_PROPS") ?: "/downloads/keys/live-test.properties")
        if (!f.exists()) return null
        // UTF-8 reader: Properties.load(InputStream) would mangle Arabic names.
        return Properties().apply { f.reader(Charsets.UTF_8).use { load(it) } }
    }

    @Test
    fun readsTheLiveStoreDocument() {
        val p = liveProps()
        assumeTrue("no live test config; skipped", p != null)
        val code = p!!.getProperty("code")
        val remote = SyncClient().pull(code)
        assumeTrue("document must exist", remote != null)
        val names = Payload.parse(remote!!.payload ?: "")
        assertEquals(p.getProperty("names").toInt(), names.size)
        assertEquals(p.getProperty("containers").toInt(), names.map { it.container }.distinct().size)
        assertEquals(true, names.any { it.name.contains(p.getProperty("sample")) })
    }

    @Test
    fun parsesTheOlderSlotLayout() {
        val raw = """{"containers":[[{"name":"أ"}],[{"name":"ب"},{"name":"ج"}]]}"""
        assertEquals(3, Payload.parse(raw).size)
        val slots = """{"slots":[[{"n":"د"}]]}"""
        assertEquals(1, Payload.parse(slots).size)
    }

    @Test
    fun parsesAFullSlotPayload() {
        val raw = """{"slots":[[{"n":"زبونة ١"}],[{"n":"زبونة ٢"},{"n":"زبونة ٣"}]]}"""
        val names = Payload.parse(raw)
        assertEquals(3, names.size)
        assertEquals(listOf(1, 2, 2), names.map { it.container })
    }
}

package com.mohammadjafari.sortview.data.store

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for the P0.3 AtomicJsonStore (rule R7 base). Covers the four
 * acceptance bullets of TODOLIST P0.3: atomic write, corrupt JSON ->
 * *.corrupt, migration, multi-thread concurrency — plus the dirty/flush
 * lifecycle that P1.1's debounce pattern depends on.
 */
@Serializable
private data class DemoDoc(
    val title: String = "",
    val count: Int = 0,
)

class AtomicJsonStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store(
        file: File,
        migrations: Map<Int, (JsonObject) -> JsonObject> = emptyMap(),
        version: Int = AtomicJsonStore.CURRENT_SCHEMA_VERSION,
    ): AtomicJsonStore<DemoDoc> = AtomicJsonStore(
        file = file,
        serializer = DemoDoc.serializer(),
        defaultFactory = { DemoDoc() },
        currentSchemaVersion = version,
        migrations = migrations,
    )

    @Test
    fun `missing file loads the default and flush materializes it atomically`() {
        val f = File(tmp.root, "demo.json")
        val s = store(f)
        assertEquals(DemoDoc(), s.load())
        assertFalse(f.exists())
        assertTrue(s.flush())
        assertTrue(f.exists())
        val text = f.readText()
        assertTrue(text.contains("\"schemaVersion\":1"))
        assertTrue(text.contains("\"title\":\"\""))
        // Atomic contract: no tmp leftover, no corrupt sibling.
        assertFalse(File(tmp.root, "demo.json.tmp").exists())
        assertFalse(File(tmp.root, "demo.json.corrupt").exists())
    }

    @Test
    fun `atomic write leaves no tmp file and survives a fresh store reload`() {
        val f = File(tmp.root, "demo.json")
        val s = store(f)
        s.updateAndFlush { it.copy(title = "hello", count = 7) }
        // A NEW store instance reads only the disk — proves the bytes landed.
        assertEquals(DemoDoc(title = "hello", count = 7), store(f).load())
        assertFalse(File(tmp.root, "demo.json.tmp").exists())
        val onDisk = Json.parseToJsonElement(f.readText()).jsonObject
        assertEquals(1, onDisk["schemaVersion"]?.jsonPrimitive?.intOrNull)
    }

    @Test
    fun `corrupt json is renamed to dot-corrupt and the store starts fresh`() {
        val f = File(tmp.root, "demo.json")
        val garbage = "{ this is definitely not json"
        f.writeText(garbage)
        val s = store(f)
        assertEquals(DemoDoc(), s.load())
        val corrupt = File(tmp.root, "demo.json.corrupt")
        assertTrue(corrupt.exists())
        // Evidence preserved verbatim, never deleted.
        assertEquals(garbage, corrupt.readText())
        assertFalse(f.exists())
    }

    @Test
    fun `after corruption a clean rewrite still works and keeps the evidence`() {
        val f = File(tmp.root, "demo.json")
        f.writeText("not json")
        val s = store(f)
        assertEquals(DemoDoc(), s.load())
        s.updateAndFlush { it.copy(count = 1) }
        assertEquals(1, store(f).load().count)
        // The quarantined copy stays around for diagnosis.
        assertTrue(File(tmp.root, "demo.json.corrupt").exists())
    }

    @Test
    fun `non-object root json is treated as corrupt too`() {
        val f = File(tmp.root, "demo.json")
        f.writeText("[1,2,3]")
        assertEquals(DemoDoc(), store(f).load())
        assertTrue(File(tmp.root, "demo.json.corrupt").exists())
    }

    @Test
    fun `migration upgrades a v1 document and the rewrite stamps v2`() {
        val f = File(tmp.root, "demo.json")
        f.writeText("""{"schemaVersion":1,"legacyTitle":"old-name","count":3}""")
        val migrations = mapOf<Int, (JsonObject) -> JsonObject>(
            1 to { doc ->
                buildJsonObject {
                    doc.forEach { (k, v) ->
                        if (k != "legacyTitle" && k != "schemaVersion") put(k, v)
                    }
                    put("title", JsonPrimitive(doc["legacyTitle"]?.jsonPrimitive?.content ?: ""))
                }
            },
        )
        val s = store(f, migrations = migrations, version = 2)
        assertEquals(DemoDoc(title = "old-name", count = 3), s.load())
        s.updateAndFlush { it.copy(count = 4) }
        val onDisk = Json.parseToJsonElement(f.readText()).jsonObject
        assertEquals(2, onDisk["schemaVersion"]?.jsonPrimitive?.intOrNull)
        assertEquals("old-name", onDisk["title"]?.jsonPrimitive?.content)
        assertEquals(4, onDisk["count"]?.jsonPrimitive?.intOrNull)
    }

    @Test
    fun `update stays in memory until flush is called`() {
        val f = File(tmp.root, "demo.json")
        val s = store(f)
        s.load()
        s.update { it.copy(title = "dirty") }
        assertFalse(f.exists())
        assertTrue(s.flush())
        assertTrue(f.exists())
        assertEquals("dirty", store(f).load().title)
    }

    @Test
    fun `flush is a no-op while nothing is dirty`() {
        val f = File(tmp.root, "demo.json")
        val original = """{"title":"a","count":0,"schemaVersion":1}"""
        f.writeText(original)
        val s = store(f)
        s.load()
        assertFalse(s.flush())
        assertEquals(original, f.readText())
        s.update { it.copy(count = 5) }
        assertTrue(s.flush())
        assertEquals(5, store(f).load().count)
    }

    @Test
    fun `concurrent updateAndFlush calls keep every single update`() {
        val f = File(tmp.root, "demo.json")
        val s = store(f)
        val pool = Executors.newFixedThreadPool(8)
        val rounds = 24
        repeat(rounds) { pool.execute { s.updateAndFlush { it.copy(count = it.count + 1) } } }
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        assertEquals(rounds, s.load().count)
        // The disk must hold ALL updates, not a torn subset.
        assertEquals(rounds, store(f).load().count)
    }

    @Test
    fun `concurrent updates aggregate in memory and one flush persists all`() {
        val f = File(tmp.root, "demo.json")
        val s = store(f)
        val pool = Executors.newFixedThreadPool(8)
        repeat(10) { pool.execute { s.update { it.copy(count = it.count + 1) } } }
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        assertFalse(f.exists())
        assertTrue(s.flush())
        assertEquals(10, store(f).load().count)
    }
}

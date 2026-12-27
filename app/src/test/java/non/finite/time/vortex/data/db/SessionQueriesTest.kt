package non.finite.time.vortex.data.db

import androidx.room.migration.bundle.SchemaBundle
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The log's two queries that read a bounded part of it, run as text against the current schema, indices
 * included. Each is written to skip most of the log, so each is held here to the plain reading it
 * stands for.
 */
class SessionQueriesTest {
    private val connections = mutableListOf<SQLiteConnection>()

    @After fun close() = connections.forEach(SQLiteConnection::close)

    @Test
    fun `the range read returns what reading the whole log would`() {
        val db = database()
        // Two members taking turns, as a pair writes them, with unmeasured rows and another
        // stopwatch's among them.
        val random = Random(1)
        var at = 0L
        repeat(400) { n ->
            val length = random.nextLong(1, 500)
            db.insert(if (n % 2 == 0) "a" else "b", at, length.takeIf { n % 17 != 0 })
            if (n % 10 == 0) db.insert("other", at, length)
            at += length
        }
        val end = at

        val plain = "SELECT id FROM sessions WHERE stopwatchId IN ('a', 'b') AND durationMs IS NOT NULL " +
            "AND startedAtWallMs < :toWallMs AND startedAtWallMs + durationMs > :fromWallMs " +
            "ORDER BY startedAtWallMs"
        fun read(sql: String, from: Long, to: Long) = db.ids(
            sql.replace(":first", "'a'").replace(":second", "'b'")
                .replace(":fromWallMs", from.toString()).replace(":toWallMs", to.toString()),
        )

        val ranges = listOf(-500L to -100L, -100L to 300L, 0L to end, end - 50 to end + 500, end to end + 500) +
            List(200) { random.nextLong(0, end).let { from -> from to from + random.nextLong(1, 5_000) } }
        ranges.forEach { (from, to) ->
            val expected = read(plain, from, to)
            assertEquals("from $from to $to", expected, read(MeasuredBetweenSql, from, to))
        }
        // Not vacuous: a range in the middle holds some rows and leaves most out.
        assertEquals(true, read(plain, end / 2, end / 2 + 2_000).size in 1..100)
    }

    @Test
    fun `nothing ended reads as no answer`() {
        val db = database()
        assertNull(db.lastEndedInterrupted())
        db.insert("a", 0, null, ended = false)
        assertNull(db.lastEndedInterrupted())
    }

    @Test
    fun `a measured last segment is a stop, an unmeasured or rebuilt one an interruption`() {
        val db = database()
        db.insert("a", 0, 100)
        assertEquals(false, db.lastEndedInterrupted())
        db.insert("b", 100, null)
        assertEquals(true, db.lastEndedInterrupted())
        db.insert("a", 200, 100)
        assertEquals(false, db.lastEndedInterrupted())
        db.insert("b", 300, 100, source = "REBUILT")
        assertEquals(true, db.lastEndedInterrupted())
    }

    @Test
    fun `the last ended segment is read past an open one, and past other stopwatches`() {
        val db = database()
        db.insert("a", 0, null)
        db.insert("b", 100, null, ended = false)
        db.insert("other", 200, 100)
        assertEquals(true, db.lastEndedInterrupted())
    }

    private fun database(): SQLiteConnection {
        val db = BundledSQLiteDriver().open(":memory:")
        connections += db
        val schemas = File("schemas/${StopwatchDatabase::class.qualifiedName}")
        val current = schemas.listFiles()!!.maxBy { it.nameWithoutExtension.toInt() }
        current.inputStream().use { SchemaBundle.deserialize(it).database }.buildCreateQueries().forEach(db::execSQL)
        return db
    }

    /** One segment. Ended unless said otherwise; a null [durationMs] is one that ended unmeasured. */
    private fun SQLiteConnection.insert(
        stopwatch: String,
        startedAtWallMs: Long,
        durationMs: Long?,
        ended: Boolean = true,
        source: String = "MANUAL",
    ) {
        val end = if (ended) startedAtWallMs + (durationMs ?: 1) else null
        execSQL(
            "INSERT INTO sessions (stopwatchId, runId, categoryId, source, startedAtWallMs, endedAtWallMs, " +
                "durationMs, pairSessionId) VALUES ('$stopwatch', 0, NULL, '$source', $startedAtWallMs, " +
                "${end ?: "NULL"}, ${durationMs ?: "NULL"}, NULL)",
        )
    }

    private fun SQLiteConnection.ids(sql: String): List<Long> = prepare(sql).use { statement ->
        buildList { while (statement.step()) add(statement.getLong(0)) }
    }

    private fun SQLiteConnection.lastEndedInterrupted(): Boolean? = prepare(
        LastEndedInterruptedSql.replace(":rebuilt", "'REBUILT'").replace(":first", "'a'").replace(":second", "'b'"),
    ).use { statement -> if (statement.step()) statement.getLong(0) != 0L else null }
}

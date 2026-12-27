package non.finite.time.vortex.data.db

import androidx.room.RoomOpenDelegate
import androidx.room.migration.Migration
import androidx.room.migration.bundle.DatabaseBundle
import androidx.room.migration.bundle.SchemaBundle
import androidx.room.util.TableInfo
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every migration in [AllMigrations], run against databases built from the exported schemas.
 *
 * By hand rather than through Room's `MigrationTestHelper`, which cannot run here: its JVM variant
 * calls a `DatabaseConfiguration` constructor the Android runtime lacks, and its Android variant needs
 * an `Instrumentation`. So this does the three things it would — build an old version from its JSON,
 * migrate, and validate as Room does on open.
 */
class MigrationTest {
    private val connections = mutableListOf<SQLiteConnection>()

    @After fun close() = connections.forEach(SQLiteConnection::close)

    @Test
    fun `the migrations are one unbroken chain up to the current version`() {
        AllMigrations.zipWithNext().forEach { (a, b) -> assertEquals(a.endVersion, b.startVersion) }
        assertEquals(openDelegate().version, AllMigrations.last().endVersion)
    }

    @Test
    fun `each migration produces exactly the next exported schema`() {
        AllMigrations.forEach { migration ->
            val db = databaseAt(migration.startVersion)
            migration.migrate(asSupportDatabase(db))
            assertMatches(schema(migration.endVersion), db, "${migration.startVersion} to ${migration.endVersion}")
        }
    }

    @Test
    fun `the whole chain passes Room's own check and keeps the log`() {
        val first = AllMigrations.first().startVersion
        val db = databaseAt(first)
        db.execSQL(
            "INSERT INTO sessions (stopwatchId, runId, categoryId, source, startedAtWallMs, endedAtWallMs, " +
                "durationMs, pairSessionId) VALUES ('default', 1, NULL, 'MANUAL', 1000, 2000, 1000, NULL)",
        )

        AllMigrations.forEach { it.migrate(asSupportDatabase(db)) }

        val validation = openDelegate().onValidateSchema(db)
        assertTrue(validation.expectedFoundMsg.orEmpty(), validation.isValid)

        // The stopwatch dates from its first session; the pair has none and the clock and countdown are
        // new, so the rest fall back to now.
        val timers = query(db, "SELECT id, createdAtWallMs FROM timers ORDER BY position") {
            it.getText(0) to it.getLong(1)
        }
        assertEquals(listOf("default", "pair", "clock", "countdown"), timers.map { it.first })
        assertEquals(1000L, timers[0].second)
        assertTrue(timers.drop(1).all { it.second > 1_700_000_000_000L })
        assertEquals(listOf(1000L), query(db, "SELECT durationMs FROM sessions") { it.getLong(0) })
    }

    @Test
    fun `drift and lava become effects over night to day, and other backgrounds stay`() {
        val db = databaseAt(21)
        db.execSQL(
            "INSERT INTO alarms (timerId, hour, minute, days, enabled, setAtWallMs, vibrate, background) VALUES " +
                "('a', 7, 0, 0, 1, 0, 1, 'drift'), ('b', 7, 0, 0, 1, 0, 1, 'lava'), " +
                "('c', 7, 0, 0, 1, 0, 1, 'sunrise'), ('d', 7, 0, 0, 1, 0, 1, NULL)",
        )

        Migration21To22.migrate(asSupportDatabase(db))

        val rows = query(db, "SELECT timerId, background, effect FROM alarms ORDER BY timerId") {
            Triple(it.getText(0), it.getTextOrNull(1), it.getTextOrNull(2))
        }
        assertEquals(
            listOf(
                Triple("a", "dawn", "drift"),
                Triple("b", "dawn", "lava"),
                Triple("c", "sunrise", null),
                Triple("d", null, null),
            ),
            rows,
        )
    }

    @Test
    fun `alarms gain sums switched off, with plus and minus on two digits ready`() {
        val db = databaseAt(22)
        db.execSQL("INSERT INTO alarms (timerId, hour, minute, days, enabled, setAtWallMs, vibrate) VALUES ('a', 7, 0, 0, 1, 0, 1)")

        Migration22To23.migrate(asSupportDatabase(db))

        val rows = query(db, "SELECT mathOn, mathDigits, mathCount, mathOperations FROM alarms") {
            listOf(it.getLong(0), it.getLong(1), it.getLong(2), it.getLong(3))
        }
        assertEquals(listOf(listOf(0L, 2L, 1L, 3L)), rows)
    }

    @Test
    fun `every timer comes out of 24 with its panel open`() {
        val db = databaseAt(24)
        db.execSQL(
            "INSERT INTO timers (id, kind, name, position, createdAtWallMs) VALUES " +
                "('default', 'STOPWATCH', NULL, 0, 0), ('screen', 'SCREEN', NULL, 1, 0)",
        )

        Migration24To25.migrate(asSupportDatabase(db))

        assertEquals(listOf(0L, 0L), query(db, "SELECT panelCollapsed FROM timers ORDER BY position") { it.getLong(0) })
    }

    @Test
    fun `every alarm comes out of 25 in no group`() {
        val db = databaseAt(25)
        db.execSQL(
            "INSERT INTO alarms (timerId, hour, minute, days, enabled, setAtWallMs, ringtone, snoozedUntilWallMs) " +
                "VALUES ('a', 7, 0, 0, 1, 0, NULL, NULL)",
        )

        Migration25To26.migrate(asSupportDatabase(db))

        assertEquals(listOf<String?>(null), query(db, "SELECT groupId FROM alarms") { it.getTextOrNull(0) })
        assertEquals(listOf(0L), query(db, "SELECT COUNT(*) FROM alarm_groups") { it.getLong(0) })
    }

    private fun SQLiteStatement.getTextOrNull(index: Int): String? = if (isNull(index)) null else getText(index)

    private fun databaseAt(version: Int): SQLiteConnection {
        val db = BundledSQLiteDriver().open(Files.createTempFile("migration", ".db").toString())
        connections += db
        schema(version).buildCreateQueries().forEach(db::execSQL)
        return db
    }

    private fun assertMatches(expected: DatabaseBundle, db: SQLiteConnection, step: String) {
        expected.entitiesByTableName.forEach { (name, entity) ->
            val columns = entity.fields.associate { field ->
                field.columnName to TableInfo.Column(
                    field.columnName, field.affinity, field.isNonNull,
                    entity.primaryKey.columnNames.indexOf(field.columnName) + 1,
                    field.defaultValue, TableInfo.CREATED_FROM_ENTITY,
                )
            }
            assertEquals("$step, table $name", columns, TableInfo.read(db, name).columns)
        }
    }

    private fun schema(version: Int): DatabaseBundle =
        File("schemas/${StopwatchDatabase::class.qualifiedName}/$version.json")
            .inputStream().use { SchemaBundle.deserialize(it).database }

    /**
     * Room's Android `Migration.migrate(SQLiteConnection)` throws for a driver connection, and every
     * migration here overrides only the `SupportSQLiteDatabase` form — so they get one that forwards
     * the only call they make.
     */
    private fun asSupportDatabase(db: SQLiteConnection) = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java),
    ) { _, method, args ->
        check(method.name == "execSQL" && args.size == 1) { "migration called ${method.name}" }
        db.execSQL(args[0] as String)
    } as SupportSQLiteDatabase

    /** Room's generated validation for the current entities. `createOpenDelegate` is protected. */
    private fun openDelegate(): RoomOpenDelegate {
        val impl = Class.forName("${StopwatchDatabase::class.qualifiedName}_Impl")
            .getDeclaredConstructor().newInstance()
        return impl.javaClass.getDeclaredMethod("createOpenDelegate")
            .apply { isAccessible = true }.invoke(impl) as RoomOpenDelegate
    }

    private fun <T> query(db: SQLiteConnection, sql: String, row: (SQLiteStatement) -> T): List<T> =
        db.prepare(sql).use { statement ->
            buildList { while (statement.step()) add(row(statement)) }
        }
}

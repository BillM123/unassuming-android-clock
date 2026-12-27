package non.finite.time.vortex.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind

@Database(
    entities = [
        StopwatchEntity::class,
        SessionEntity::class,
        LapEntity::class,
        GoalReachEntity::class,
        TimerEntity::class, // [s13]
        GoalEntity::class, // [s13b]
        AlarmEntity::class,
        AlarmGroupEntity::class,
    ],
    // v2 (PLAN §12.3): pairSessionId on stopwatches and sessions.
    // v3 (PLAN §13.7): the goal_reaches log.
    // v4 (stage 13 step 2a): the timers registry — and the first version with a real migration.
    // v5 (stage 13 step 2b): per-timer settings on the registry, and the goals table.
    // v6 (PLAN §18.1 step 2): per-timer notification and colour on the registry. [flip2]
    // v7 (PLAN §18.1 step 3b): the remembered custom colour. [picker]
    // v8 (PLAN §18.4.C): the clock's row; no schema change. [clock]
    // v9 (stage 9): the countdown's row and its duration.
    // v10 (stage 9): whether a countdown rings until stopped.
    // v11 (stage 9): a countdown's add-time step, and the time added to its current run.
    // v12 (stage 9): the remembered custom add-time step.
    // v13 (stage 13 step 4c): deleting a timer, and switching one off.
    // v14 (PLAN §18.4.C): the alarms table.
    // v15 (PLAN §18.4.D step j): an alarm's vibrate switch, and its background picture ahead of use.
    // v16 (PLAN §18.4.D step j): an alarm's ring look.
    // v17 (PLAN §18.4.D step j): its sound's title and artist, kept.
    // v18 (stage 9): a countdown's sound, with its title and artist.
    // v19: a pair's target share for its first member.
    // v20: two indices on the log, for a stopwatch's open segment and its segments over a range.
    // v23: an alarm's sums before stopping.
    // v24: an alarm chosen to win its set's ring.
    // v25: a page's panel folded away.
    // v26 (PLAN §22): alarm groups.
    version = 26,
    exportSchema = true,
)
abstract class StopwatchDatabase : RoomDatabase() {
    abstract fun stopwatchDao(): StopwatchDao
    abstract fun sessionDao(): SessionDao
    abstract fun lapDao(): LapDao
    abstract fun goalReachDao(): GoalReachDao
    abstract fun timerDao(): TimerDao // [s13]
    abstract fun goalDao(): GoalDao // [s13b]
    abstract fun alarmDao(): AlarmDao
    abstract fun alarmGroupDao(): AlarmGroupDao

    companion object {
        /**
         * [allowDestructiveMigration] wipes the database whenever the schema hash stops matching,
         * instead of throwing. That turns every edit to `Entities.kt` from "crash on launch, go run
         * `adb shell pm clear`" into nothing at all — but it is silent data loss, so it is gated on
         * `BuildConfig.DEBUG` at the call site and must never be true in a release build.
         */
        fun create(context: Context, allowDestructiveMigration: Boolean): StopwatchDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                StopwatchDatabase::class.java,
                "stopwatch.db",
            ).apply {
                // [s13] A real migration now exists, and Room prefers it to the destructive fallback,
                // so debug builds take the same upgrade path release does. The fallback still covers
                // a schema edit that has no migration yet. A migration whose result does not match
                // the schema is a crash on launch, not a wipe — the fallback never sees it.
                addMigrations(*AllMigrations.toTypedArray())
                addCallback(SeedBuiltInTimers)
                if (allowDestructiveMigration) fallbackToDestructiveMigration(dropAllTables = true)
            }.build()
    }
}

/** In order. `MigrationTest` runs every entry, so a migration missing from here is caught there. */
internal val AllMigrations: List<Migration> =
    listOf(Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13, Migration13To14, Migration14To15, Migration15To16, Migration16To17, Migration17To18, Migration18To19, Migration19To20, Migration20To21, Migration21To22, Migration22To23, Migration23To24, Migration24To25, Migration25To26)

// [s13] ---- v3 -> v4: the timers registry (stage 13, step 2a) ----

/**
 * Copied from Room's own `createSql` in `app/schemas/.../4.json`, because Room validates the table
 * after the migration and refuses to open on any difference — a hand-written `CREATE` that is merely
 * equivalent is not enough.
 */
private const val CreateTimers =
    "CREATE TABLE IF NOT EXISTS `timers` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT, " +
        "`position` INTEGER NOT NULL, `createdAtWallMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"

/**
 * The two timers that existed before the registry: the stopwatch at position 0, the pair at 1, both
 * unnamed. One statement for both the upgrade and a fresh install, so the two cannot drift.
 *
 * `createdAtWallMs` is when each first ran, read from the log — on an upgrade that is the honest
 * answer to "when was this made", and on a fresh install the log is empty, `MIN` is null and it falls
 * back to now. It is a label (§1.1), so second precision from SQLite's clock is plenty.
 *
 * `OR IGNORE` because a fresh database is created *at* v4: Room runs `onCreate` and no migration, but
 * nothing about this should be able to insert a timer twice under any ordering.
 */
private val InsertBuiltInTimers = run {
    val now = "CAST(strftime('%s','now') AS INTEGER) * 1000"
    val stopwatch = TimerKind.STOPWATCH.stopwatchIds(TimerId.DEFAULT)
    val pair = TimerKind.PAIR.stopwatchIds(TimerId.PAIR)
    fun firstRun(ids: List<StopwatchId>) =
        "COALESCE((SELECT MIN(startedAtWallMs) FROM sessions WHERE stopwatchId IN " +
            ids.joinToString(prefix = "(", postfix = ")") { "'${it.value}'" } + "), $now)"
    "INSERT OR IGNORE INTO `timers` (id, kind, name, position, createdAtWallMs) VALUES " +
        "('${TimerId.DEFAULT.value}', '${TimerKind.STOPWATCH.name}', NULL, 0, ${firstRun(stopwatch)}), " +
        "('${TimerId.PAIR.value}', '${TimerKind.PAIR.name}', NULL, 1, ${firstRun(pair)})"
}

internal object Migration3To4 : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(CreateTimers)
        db.execSQL(InsertBuiltInTimers)
    }
}

// [s13b] ---- v4 -> v5: per-timer settings and goals (stage 13, step 2b) ----

/**
 * Only the schema. The *values* come out of DataStore, which a migration cannot read — that copy is
 * `SettingsRepository`'s, at startup, after the database is open. Until it runs every flag reads as
 * its default, which is why the settings flow does not emit before it has.
 *
 * The `CREATE` is Room's own `createSql` from `5.json`, for [CreateTimers]'s reason; the `ALTER`s
 * match the `defaultValue = "0"` on `TimerEntity`, which Room checks the same way.
 */
internal object Migration4To5 : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `symbolClock` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `keepAwake` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `resetMode` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `goals` (`timerId` TEXT NOT NULL, `targetMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`timerId`, `targetMs`))",
        )
    }
}

// [flip2] ---- v5 -> v6: per-timer notification and colour (PLAN §18.1, step 2) ----

/**
 * Two columns, and nothing to copy: a timer that existed before this showed in the shade whenever the
 * app-wide switch let it, which is exactly what `notification` = 1 and that switch still say together.
 * The defaults match `TimerEntity`'s, which Room checks against the table after the migration — `1`
 * for the flag, and no default at all for the nullable colour.
 */
internal object Migration5To6 : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `notification` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `colour` INTEGER")
    }
}

// [picker] ---- v6 -> v7: the remembered custom colour (PLAN §18.1, step 3b) ----

/**
 * One nullable column, nothing to copy. A timer whose colour was set before this could have had it
 * from the picker only if the picker existed, and it did not — so every existing colour is a preset and
 * there is no custom colour to recover.
 */
internal object Migration6To7 : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `customColour` INTEGER")
    }
}

// [clock] ---- v7 -> v8: the clock's row (PLAN §18.4.C) ----

/**
 * The clock, after whatever is already there, so the overview order of existing timers is untouched.
 * `OR IGNORE` for [InsertBuiltInTimers]' reason. Made up front rather than on demand as the tracker's
 * is, because the clock is on from the start: a row that only appeared once something wrote to it
 * would leave its first colour with nowhere to go.
 */
private val InsertClock =
    "INSERT OR IGNORE INTO `timers` (id, kind, name, position, createdAtWallMs) VALUES " +
        "('${TimerId.CLOCK.value}', '${TimerKind.CLOCK.name}', NULL, " +
        "(SELECT COALESCE(MAX(position) + 1, 0) FROM `timers`), CAST(strftime('%s','now') AS INTEGER) * 1000)"

internal object Migration7To8 : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(InsertClock)
    }
}

// ---- v8 -> v9: the countdown (stage 9) ----

/** Up front and last, for [InsertClock]'s reasons: its page is on from the start. */
private val InsertCountdown =
    "INSERT OR IGNORE INTO `timers` (id, kind, name, position, createdAtWallMs) VALUES " +
        "('${TimerId.COUNTDOWN.value}', '${TimerKind.COUNTDOWN.name}', NULL, " +
        "(SELECT COALESCE(MAX(position) + 1, 0) FROM `timers`), CAST(strftime('%s','now') AS INTEGER) * 1000)"

internal object Migration8To9 : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `durationMs` INTEGER")
        db.execSQL(InsertCountdown)
    }
}

internal object Migration9To10 : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `ringUntilStopped` INTEGER NOT NULL DEFAULT 1")
    }
}

internal object Migration10To11 : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `addStepMs` INTEGER NOT NULL DEFAULT 60000")
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `extraMs` INTEGER NOT NULL DEFAULT 0")
    }
}

internal object Migration11To12 : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `customAddStepMs` INTEGER")
    }
}

internal object Migration12To13 : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `deletedAtWallMs` INTEGER")
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `enabled` INTEGER NOT NULL DEFAULT 1")
    }
}

/** Room's own `createSql` from `14.json`, for [CreateTimers]'s reason. */
internal object Migration13To14 : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `alarms` (`timerId` TEXT NOT NULL, `hour` INTEGER NOT NULL, " +
                "`minute` INTEGER NOT NULL, `days` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, " +
                "`setAtWallMs` INTEGER NOT NULL, `ringtone` TEXT, `snoozedUntilWallMs` INTEGER, " +
                "PRIMARY KEY(`timerId`))",
        )
    }
}

/** Every alarm vibrated before the switch existed, so on is what they keep. */
internal object Migration14To15 : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `vibrate` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `background` TEXT")
    }
}

/** One nullable column: every alarm so far wears the default look. */
internal object Migration15To16 : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `ringLook` TEXT")
    }
}

/** Nulls, read again once from the sound itself the first time the menu shows it. */
internal object Migration16To17 : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `ringtoneTitle` TEXT")
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `ringtoneArtist` TEXT")
    }
}

/** Nulls: every countdown so far rang with the default alarm sound. */
internal object Migration17To18 : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `ringtone` TEXT")
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `ringtoneTitle` TEXT")
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `ringtoneArtist` TEXT")
    }
}

/** Null: every alarm so far takes the default notice. */
internal object Migration20To21 : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `noticeMs` INTEGER")
    }
}

/**
 * Drift and Lava were backgrounds; now they are effects over one. Each keeps the night-to-day it came
 * with, as the `dawn` background, so an alarm rings exactly as it did.
 */
internal object Migration21To22 : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `effect` TEXT")
        db.execSQL("UPDATE `alarms` SET `effect` = `background`, `background` = 'dawn' WHERE `background` IN ('drift', 'lava')")
    }
}

/** Off for every alarm, with the sums it gets when first switched on. */
internal object Migration22To23 : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `mathOn` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `mathDigits` INTEGER NOT NULL DEFAULT 2")
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `mathCount` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `mathOperations` INTEGER NOT NULL DEFAULT 3")
    }
}

/** Null: no alarm has been chosen to win a ring. */
internal object Migration23To24 : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `winsAtWallMs` INTEGER")
    }
}

/** Every panel open, as every page showed its panel before it could be folded away for good. */
internal object Migration24To25 : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `panelCollapsed` INTEGER NOT NULL DEFAULT 0")
    }
}

/** No groups, and every alarm in none. Copied from Room's `createSql` in 26.json, as Migration3To4's is. */
internal object Migration25To26 : Migration(25, 26) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `alarm_groups` (`id` TEXT NOT NULL, `name` TEXT, `hour` INTEGER NOT NULL, " +
                "`minute` INTEGER NOT NULL, `days` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, " +
                "`setAtWallMs` INTEGER NOT NULL, `vibrate` INTEGER NOT NULL, `noticeMs` INTEGER, " +
                "`mathOn` INTEGER NOT NULL, `mathDigits` INTEGER NOT NULL, `mathCount` INTEGER NOT NULL, " +
                "`mathOperations` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("ALTER TABLE `alarms` ADD COLUMN `groupId` TEXT")
    }
}

/** Null: no pair has a target yet. */
internal object Migration18To19 : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `timers` ADD COLUMN `targetPercent` INTEGER")
    }
}

/** Indices only, under the names Room gives them: it checks those after the migration too. */
internal object Migration19To20 : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_sessions_stopwatchId_endedAtWallMs` " +
                "ON `sessions` (`stopwatchId`, `endedAtWallMs`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_sessions_stopwatchId_startedAtWallMs` " +
                "ON `sessions` (`stopwatchId`, `startedAtWallMs`)",
        )
    }
}

/** A fresh install is created at the current version and never migrates, so it seeds here instead. */
private object SeedBuiltInTimers : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL(InsertBuiltInTimers)
        db.execSQL(InsertClock) // [clock]
        db.execSQL(InsertCountdown)
    }
}

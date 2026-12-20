package site.shoyabsiddique.wristplanner.data

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import site.shoyabsiddique.wristplanner.reminders.Kind
import site.shoyabsiddique.wristplanner.reminders.Reminder
import site.shoyabsiddique.wristplanner.health.Night
import site.shoyabsiddique.wristplanner.health.Sleep
import site.shoyabsiddique.wristplanner.health.HealthRecord
import site.shoyabsiddique.wristplanner.health.LabResult
import site.shoyabsiddique.wristplanner.strength.Muscle
import site.shoyabsiddique.wristplanner.strength.Planned
import site.shoyabsiddique.wristplanner.strength.Routine
import site.shoyabsiddique.wristplanner.strength.SetLog
import org.json.JSONArray
import org.json.JSONObject
import site.shoyabsiddique.wristplanner.workout.Workout
import site.shoyabsiddique.wristplanner.workout.Cardio
import site.shoyabsiddique.wristplanner.workout.Plan
import site.shoyabsiddique.wristplanner.workout.Slot
import site.shoyabsiddique.wristplanner.workout.Training
import java.time.LocalDate

/** Hrv is measured by the phone camera, not the watch; its value is RMSSD in ms. */
enum class Metric { HeartRate, SpO2, Steps, Hrv }

data class Sample(val at: Long, val value: Int)

/** What the user did with one occurrence. [until] is only set for a snooze. */
data class Mark(val reminderId: Long, val at: Long, val status: String, val until: Long)

/** The phone is the source of truth; the watch is restored from here. */
object Store {
    private lateinit var helper: SQLiteOpenHelper
    private lateinit var prefs: SharedPreferences

    /** Changes whenever anything is written, so screens know to read again. */
    val revision = MutableStateFlow(0)

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        helper = object : SQLiteOpenHelper(context, "wrist.db", null, 3) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, " +
                        "start INTEGER, finish INTEGER, every INTEGER, days INTEGER, date INTEGER, " +
                        "urgent INTEGER, enabled INTEGER, kind TEXT)",
                )
                db.execSQL(
                    "CREATE TABLE marks (reminder INTEGER, at INTEGER, status TEXT, until INTEGER, " +
                        "PRIMARY KEY (reminder, at))",
                )
                db.execSQL("CREATE TABLE samples (metric TEXT, at INTEGER, value INTEGER)")
                createWorkouts(db)
                createSleep(db)
            }

            // Added without a new database version, so an older build still opens the same file.
            override fun onOpen(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS sets (at INTEGER PRIMARY KEY, exercise TEXT, muscle TEXT, weight REAL, reps INTEGER)")
            }

            override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
                if (from < 2) createWorkouts(db)
                if (from < 3) createSleep(db)
            }
        }
    }

    private fun createWorkouts(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE IF NOT EXISTS workouts (start INTEGER PRIMARY KEY, finish INTEGER, type INTEGER, seconds INTEGER, " +
            "steps INTEGER, distance INTEGER, calories INTEGER, heart INTEGER, readings TEXT)",
    )

    private fun createSleep(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE IF NOT EXISTS sleep (day INTEGER PRIMARY KEY, marks TEXT)")

    private fun changed() = revision.update { it + 1 }

    /** Newest first. */
    fun nights(): List<Night> = query("SELECT * FROM sleep ORDER BY day DESC") { row ->
        val marks = Sleep.marks(row.getString(1).split(",").map { it.toInt() })
        marks?.let { Sleep.night(LocalDate.ofEpochDay(row.getLong(0)), it) }
    }.filterNotNull()

    fun hasNight(date: LocalDate): Boolean =
        query("SELECT 1 FROM sleep WHERE day = ?", date.toEpochDay()) { true }.isNotEmpty()

    /**
     * Keeps a night as the watch sent it. The same bytes already stored under another day are
     * not saved again, because the watch moves its day on at an hour that is only assumed here.
     */
    @Synchronized
    fun saveNight(date: LocalDate, bytes: List<Int>) {
        val text = bytes.joinToString(",")
        if (query("SELECT 1 FROM sleep WHERE marks = ?", text) { true }.isNotEmpty()) return
        val values = ContentValues().apply {
            put("day", date.toEpochDay())
            put("marks", text)
        }
        helper.writableDatabase.insertWithOnConflict("sleep", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    private fun <T> query(sql: String, vararg args: Any, row: (Cursor) -> T): List<T> =
        helper.readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { cursor ->
            buildList { while (cursor.moveToNext()) add(row(cursor)) }
        }

    fun reminders(): List<Reminder> = query("SELECT * FROM reminders ORDER BY start, id") {
        Reminder(
            id = it.getLong(0),
            title = it.getString(1),
            start = it.getInt(2),
            end = it.getInt(3),
            everyMinutes = it.getInt(4),
            days = it.getInt(5),
            date = if (it.isNull(6)) null else LocalDate.ofEpochDay(it.getLong(6)),
            urgent = it.getInt(7) == 1,
            enabled = it.getInt(8) == 1,
            kind = Kind.valueOf(it.getString(9)),
        )
    }

    fun save(reminder: Reminder) {
        val values = ContentValues().apply {
            if (reminder.id != 0L) put("id", reminder.id)
            put("title", reminder.title)
            put("start", reminder.start)
            put("finish", reminder.end)
            put("every", reminder.everyMinutes)
            put("days", reminder.days)
            put("date", reminder.date?.toEpochDay())
            put("urgent", if (reminder.urgent) 1 else 0)
            put("enabled", if (reminder.enabled) 1 else 0)
            put("kind", reminder.kind.name)
        }
        helper.writableDatabase.insertWithOnConflict("reminders", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    fun delete(id: Long) {
        helper.writableDatabase.delete("reminders", "id = ?", arrayOf("$id"))
        helper.writableDatabase.delete("marks", "reminder = ?", arrayOf("$id"))
        changed()
    }

    fun mark(mark: Mark) {
        val values = ContentValues().apply {
            put("reminder", mark.reminderId)
            put("at", mark.at)
            put("status", mark.status)
            put("until", mark.until)
        }
        helper.writableDatabase.insertWithOnConflict("marks", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    fun marks(since: Long): List<Mark> = query("SELECT * FROM marks WHERE at >= ? OR until >= ?", since, since) {
        Mark(it.getLong(0), it.getLong(1), it.getString(2), it.getLong(3))
    }

    fun record(metric: Metric, value: Int, at: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("metric", metric.name)
            put("at", at)
            put("value", value)
        }
        helper.writableDatabase.insert("samples", null, values)
        changed()
    }

    /** Adds the samples whose time is not stored yet, so importing twice changes nothing. */
    @Synchronized
    fun recordMissing(metric: Metric, samples: List<Sample>) {
        val db = helper.writableDatabase
        var added = 0
        db.beginTransaction()
        try {
            samples.forEach { sample ->
                val known = query("SELECT 1 FROM samples WHERE metric = ? AND at = ?", metric.name, sample.at) { true }
                if (known.isEmpty()) {
                    db.insert("samples", null, ContentValues().apply {
                        put("metric", metric.name)
                        put("at", sample.at)
                        put("value", sample.value)
                    })
                    added++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (added > 0) changed()
    }

    /** Newest first. */
    fun workouts(): List<Workout> = query("SELECT * FROM workouts ORDER BY start DESC") {
        Workout(
            startedAt = it.getLong(0), endedAt = it.getLong(1), type = it.getInt(2), seconds = it.getInt(3),
            steps = it.getInt(4), distance = it.getInt(5), calories = it.getInt(6), averageHeart = it.getInt(7),
            heart = it.getString(8).split(",").filter { value -> value.isNotEmpty() }.map { value -> value.toInt() },
        )
    }

    fun hasWorkout(startedAt: Long): Boolean =
        query("SELECT 1 FROM workouts WHERE start = ?", startedAt) { true }.isNotEmpty()

    /** A workout is keyed by its start time, so syncing the same one twice changes nothing. */
    fun saveWorkout(workout: Workout) {
        val values = ContentValues().apply {
            put("start", workout.startedAt)
            put("finish", workout.endedAt)
            put("type", workout.type)
            put("seconds", workout.seconds)
            put("steps", workout.steps)
            put("distance", workout.distance)
            put("calories", workout.calories)
            put("heart", workout.averageHeart)
            put("readings", workout.heart.joinToString(","))
        }
        helper.writableDatabase.insertWithOnConflict("workouts", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    fun samples(metric: Metric, since: Long): List<Sample> =
        query("SELECT at, value FROM samples WHERE metric = ? AND at >= ? ORDER BY at", metric.name, since) {
            Sample(it.getLong(0), it.getInt(1))
        }

    fun latest(metric: Metric): Sample? =
        query("SELECT at, value FROM samples WHERE metric = ? ORDER BY at DESC LIMIT 1", metric.name) {
            Sample(it.getLong(0), it.getInt(1))
        }.firstOrNull()

    /** Oldest first. */
    fun sets(since: Long): List<SetLog> = query("SELECT * FROM sets WHERE at >= ? ORDER BY at", since) {
        SetLog(it.getLong(0), it.getString(1), Muscle.valueOf(it.getString(2)), it.getDouble(3), it.getInt(4))
    }

    fun logSet(set: SetLog) {
        val values = ContentValues().apply {
            put("at", set.at)
            put("exercise", set.exercise)
            put("muscle", set.muscle.name)
            put("weight", set.weight)
            put("reps", set.reps)
        }
        helper.writableDatabase.insertWithOnConflict("sets", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    fun deleteSet(set: SetLog) {
        helper.writableDatabase.delete("sets", "at = ?", arrayOf("${set.at}"))
        changed()
    }

    fun routines(): List<Routine> {
        val all = JSONArray(prefs.getString("routines", null) ?: "[]")
        return (0 until all.length()).map { i ->
            val routine = all.getJSONObject(i)
            val list = routine.getJSONArray("exercises")
            Routine(
                routine.getLong("id"), routine.getString("name"),
                (0 until list.length()).map { j ->
                    val e = list.getJSONObject(j)
                    Planned(e.getString("name"), Muscle.valueOf(e.getString("muscle")), e.getInt("sets"), e.getInt("reps"), e.getDouble("weight"), e.getInt("rest"))
                },
            )
        }
    }

    fun saveRoutine(routine: Routine) {
        val others = routines()
        val all = if (others.any { it.id == routine.id }) others.map { if (it.id == routine.id) routine else it } else others + routine
        writeRoutines(all)
    }

    fun deleteRoutine(id: Long) = writeRoutines(routines().filterNot { it.id == id })

    private fun writeRoutines(all: List<Routine>) = edit {
        val text = JSONArray(all.map { routine ->
            JSONObject().put("id", routine.id).put("name", routine.name).put("exercises", JSONArray(routine.exercises.map {
                JSONObject().put("name", it.name).put("muscle", it.muscle.name).put("sets", it.sets)
                    .put("reps", it.reps).put("weight", it.weight).put("rest", it.rest)
            }))
        }).toString()
        putString("routines", text)
    }

    /** Habits logged on each day. */
    fun journal(): Map<LocalDate, Set<String>> {
        val all = JSONObject(prefs.getString("journal", null) ?: "{}")
        return all.keys().asSequence().associate { day ->
            val list = all.getJSONArray(day)
            LocalDate.ofEpochDay(day.toLong()) to (0 until list.length()).map { list.getString(it) }.toSet()
        }
    }

    fun setHabit(date: LocalDate, habit: String, on: Boolean) {
        val all = journal().toMutableMap()
        all[date] = all[date].orEmpty().let { if (on) it + habit else it - habit }
        val json = JSONObject()
        // A day with nothing ticked is not a journal day.
        all.filterValues { it.isNotEmpty() }.forEach { (day, habits) -> json.put("${day.toEpochDay()}", JSONArray(habits.toList())) }
        edit { putString("journal", json.toString()) }
    }

    private val builtInHabits = listOf("Late meal", "Late caffeine", "Alcohol", "Screen in bed", "Exercise", "Sunlight", "Reading", "Meditation")

    fun habits(): List<String> {
        val own = JSONArray(prefs.getString("habits", null) ?: "[]")
        return (builtInHabits + (0 until own.length()).map { own.getString(it) }).distinct()
    }

    fun addHabit(name: String) = edit { putString("habits", JSONArray(habits() - builtInHabits.toSet() + name).toString()) }

    var cycleOn: Boolean
        get() = prefs.getBoolean("cycleOn", false)
        set(value) = edit { putBoolean("cycleOn", value) }

    /** First days of logged periods. */
    fun periods(): Set<LocalDate> =
        prefs.getStringSet("periods", emptySet()).orEmpty().map { LocalDate.ofEpochDay(it.toLong()) }.toSet()

    fun setPeriod(date: LocalDate, on: Boolean) {
        val all = (if (on) periods() + date else periods() - date).map { "${it.toEpochDay()}" }.toSet()
        edit { putStringSet("periods", all) }
    }

    /** The interval sessions, starting with the built-in ones until they are changed. */
    fun cardios(): List<Cardio> {
        val text = prefs.getString("cardio", null) ?: return Training.presets
        val all = JSONArray(text)
        return (0 until all.length()).map { all.getJSONObject(it) }.map {
            Cardio(it.getLong("id"), it.getString("name"), it.getInt("warmup"), it.getInt("work"), it.getInt("rest"), it.getInt("rounds"), it.getInt("cooldown"))
        }
    }

    fun saveCardio(session: Cardio) {
        val others = cardios()
        writeCardios(if (others.any { it.id == session.id }) others.map { if (it.id == session.id) session else it } else others + session)
    }

    fun deleteCardio(id: Long) = writeCardios(cardios().filterNot { it.id == id })

    private fun writeCardios(all: List<Cardio>) = edit {
        putString("cardio", JSONArray(all.map {
            JSONObject().put("id", it.id).put("name", it.name).put("warmup", it.warmup).put("work", it.work)
                .put("rest", it.rest).put("rounds", it.rounds).put("cooldown", it.cooldown)
        }).toString())
    }

    /** Finished interval sessions as (session id, when it ended). */
    fun cardioLog(): List<Pair<Long, Long>> =
        prefs.getStringSet("cardioLog", emptySet()).orEmpty().map { it.substringBefore(':').toLong() to it.substringAfter(':').toLong() }

    fun logCardio(id: Long, at: Long) {
        val all = prefs.getStringSet("cardioLog", emptySet()).orEmpty() + "$id:$at"
        edit { putStringSet("cardioLog", all) }
    }

    fun plan(): Plan? {
        val json = JSONObject(prefs.getString("plan", null) ?: return null)
        val days = json.getJSONObject("days")
        return Plan(
            json.getString("name"), LocalDate.ofEpochDay(json.getLong("start")), json.getInt("weeks"),
            days.keys().asSequence().associate {
                val slot = days.getJSONObject(it)
                it.toInt() to Slot(slot.getBoolean("cardio"), slot.getLong("id"))
            },
        )
    }

    fun savePlan(plan: Plan?) = edit {
        if (plan == null) {
            remove("plan")
        } else {
            val days = JSONObject()
            plan.days.forEach { (day, slot) -> days.put("$day", JSONObject().put("cardio", slot.cardio).put("id", slot.id)) }
            putString("plan", JSONObject().put("name", plan.name).put("start", plan.start.toEpochDay()).put("weeks", plan.weeks).put("days", days).toString())
        }
    }

    private fun array(key: String): List<JSONObject> {
        val all = JSONArray(prefs.getString(key, null) ?: "[]")
        return (0 until all.length()).map { all.getJSONObject(it) }
    }

    private fun writeArray(key: String, all: List<JSONObject>) = edit { putString(key, JSONArray(all).toString()) }

    fun labs(): List<LabResult> = array("labs").map {
        LabResult(it.getLong("id"), it.getString("marker"), it.getString("unit"), it.getDouble("value"), LocalDate.ofEpochDay(it.getLong("day")))
    }

    fun addLab(result: LabResult) = writeArray(
        "labs",
        array("labs") + JSONObject().put("id", result.id).put("marker", result.marker).put("unit", result.unit)
            .put("value", result.value).put("day", result.date.toEpochDay()),
    )

    fun deleteLab(id: Long) = writeArray("labs", array("labs").filterNot { it.getLong("id") == id })

    fun healthRecords(): List<HealthRecord> = array("records").map {
        HealthRecord(
            it.getLong("id"), it.getString("title"), it.getString("note"), LocalDate.ofEpochDay(it.getLong("day")),
            it.optString("file").ifEmpty { null },
        )
    }

    fun addRecord(record: HealthRecord) = writeArray(
        "records",
        array("records") + JSONObject().put("id", record.id).put("title", record.title).put("note", record.note)
            .put("day", record.date.toEpochDay()).put("file", record.file ?: ""),
    )

    fun deleteRecord(id: Long) = writeArray("records", array("records").filterNot { it.getLong("id") == id })

    var birthYear: Int?
        get() = prefs.getInt("birthYear", 0).takeIf { it > 0 }
        set(value) = edit { putInt("birthYear", value ?: 0) }

    /** About the person, for the body ages. Weight is kept in tenths of a kilogram. */
    var male: Boolean?
        get() = prefs.getInt("male", -1).let { if (it < 0) null else it == 1 }
        set(value) = edit { putInt("male", if (value == null) -1 else if (value) 1 else 0) }

    var heightCm: Int?
        get() = prefs.getInt("heightCm", 0).takeIf { it > 0 }
        set(value) = edit { putInt("heightCm", value ?: 0) }

    var weightTenths: Int?
        get() = prefs.getInt("weightTenths", 0).takeIf { it > 0 }
        set(value) = edit { putInt("weightTenths", value ?: 0) }

    var waistCm: Int?
        get() = prefs.getInt("waistCm", 0).takeIf { it > 0 }
        set(value) = edit { putInt("waistCm", value ?: 0) }

    private val tables = listOf("reminders", "marks", "samples", "workouts", "sleep", "sets")

    /** Every stored row and setting, for a backup. */
    fun dump(): JSONObject {
        val data = JSONObject()
        tables.forEach { table ->
            data.put(table, JSONArray(query("SELECT * FROM $table") { row ->
                val json = JSONObject()
                for (i in 0 until row.columnCount) {
                    when (row.getType(i)) {
                        Cursor.FIELD_TYPE_INTEGER -> json.put(row.getColumnName(i), row.getLong(i))
                        Cursor.FIELD_TYPE_FLOAT -> json.put(row.getColumnName(i), row.getDouble(i))
                        Cursor.FIELD_TYPE_STRING -> json.put(row.getColumnName(i), row.getString(i))
                    }
                }
                json
            }))
        }
        val settings = JSONObject()
        prefs.all.forEach { (key, value) ->
            val (type, stored) = when (value) {
                is Boolean -> "b" to value
                is Int -> "i" to value
                is Long -> "l" to value
                is String -> "s" to value
                is Set<*> -> "set" to JSONArray(value.toList())
                else -> return@forEach
            }
            settings.put(key, JSONObject().put("t", type).put("v", stored))
        }
        return JSONObject().put("app", "dhakdhak").put("format", 1).put("tables", data).put("settings", settings)
    }

    /** Replaces everything with a [dump]. Throws, leaving the stored data alone, when it is not one. */
    @Synchronized
    fun load(backup: JSONObject) {
        require(backup.optString("app") == "dhakdhak" && backup.optInt("format") == 1)
        val data = backup.getJSONObject("tables")
        val settings = backup.getJSONObject("settings")
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            tables.forEach { table ->
                db.delete(table, null, null)
                val rows = data.getJSONArray(table)
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val values = ContentValues()
                    row.keys().forEach { column ->
                        when (val value = row.get(column)) {
                            is Int -> values.put(column, value)
                            is Long -> values.put(column, value)
                            is Number -> values.put(column, value.toDouble())
                            else -> values.put(column, value.toString())
                        }
                    }
                    db.insertOrThrow(table, null, values)
                }
            }
            val editor = prefs.edit().clear()
            settings.keys().forEach { key ->
                val entry = settings.getJSONObject(key)
                when (entry.getString("t")) {
                    "b" -> editor.putBoolean(key, entry.getBoolean("v"))
                    "i" -> editor.putInt(key, entry.getInt("v"))
                    "l" -> editor.putLong(key, entry.getLong("v"))
                    "s" -> editor.putString(key, entry.getString("v"))
                    "set" -> entry.getJSONArray("v").let { list ->
                        editor.putStringSet(key, (0 until list.length()).map { list.getString(it) }.toSet())
                    }
                }
            }
            // Settings are written last, once every row has gone in.
            editor.commit()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed()
    }

    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        changed()
    }

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(value) = edit { putBoolean("onboarded", value) }
    var address: String?
        get() = prefs.getString("address", null)
        set(value) = edit { putString("address", value) }
    var watchName: String
        get() = prefs.getString("watchName", null) ?: "No watch"
        set(value) = edit { putString("watchName", value) }
    var battery: Int
        get() = prefs.getInt("battery", -1)
        set(value) = edit { putInt("battery", value) }
    var lastSync: Long
        get() = prefs.getLong("lastSync", 0)
        set(value) = edit { putLong("lastSync", value) }
    var stepGoal: Int
        get() = prefs.getInt("stepGoal", 8_000)
        set(value) = edit { putInt("stepGoal", value) }

    var readingGoal: Int
        get() = prefs.getInt("readingGoal", 12)
        set(value) = edit { putInt("readingGoal", value) }

    /** Meeting occurrences the watch has already been told about. */
    var meetingsTold: Set<String>
        get() = prefs.getStringSet("meetingsTold", null)?.toSet().orEmpty()
        set(value) = edit { putStringSet("meetingsTold", value) }

    /** When the wearer said they got into bed, newest last. The watch cannot see this moment. */
    var inBedTimes: List<Long>
        get() = (prefs.getString("inBed", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }
        set(value) = edit { putString("inBed", value.takeLast(120).joinToString(",")) }

    /** Whether the sleep chart draws heart rate over the stages. */
    var sleepHeart: Boolean
        get() = prefs.getBoolean("sleepHeart", false)
        set(value) = edit { putBoolean("sleepHeart", value) }

    /** Hours of sleep to aim for. */
    var sleepGoal: Int
        get() = prefs.getInt("sleepGoal", 8)
        set(value) = edit { putInt("sleepGoal", value) }

    var maxHeartRate: Int
        get() = prefs.getInt("maxHeartRate", 190)
        set(value) = edit { putInt("maxHeartRate", value) }

    var restoreTime: Boolean
        get() = prefs.getBoolean("restoreTime", true)
        set(value) = edit { putBoolean("restoreTime", value) }
    var restoreAlarms: Boolean
        get() = prefs.getBoolean("restoreAlarms", true)
        set(value) = edit { putBoolean("restoreAlarms", value) }
    /** Off: the phone only shows a reminder when the watch could not take it. */
    var phoneToo: Boolean
        get() = prefs.getBoolean("phoneToo", false)
        set(value) = edit { putBoolean("phoneToo", value) }
    var quietHours: Boolean
        get() = prefs.getBoolean("quietHours", true)
        set(value) = edit { putBoolean("quietHours", value) }

    /** The user's rules as saved text, or null before any change. */
    var rules: String?
        get() = prefs.getString("rules", null)
        set(value) = edit { putString("rules", value) }

    // What the rules have already done, so they do not repeat themselves.
    var batteryWarned: Boolean
        get() = prefs.getBoolean("batteryWarned", false)
        set(value) = prefs.edit().putBoolean("batteryWarned", value).apply()
    var lastNudge: Long
        get() = prefs.getLong("lastNudge", 0)
        set(value) = prefs.edit().putLong("lastNudge", value).apply()
    var meetingChecked: Long
        get() = prefs.getLong("meetingChecked", 0)
        set(value) = prefs.edit().putLong("meetingChecked", value).apply()
    var alarmDay: Long
        get() = prefs.getLong("alarmDay", 0)
        set(value) = prefs.edit().putLong("alarmDay", value).apply()

    /** Whether the watch's alarm slot currently holds one of ours. */
    var alarmPushed: Boolean
        get() = prefs.getBoolean("alarmPushed", false)
        set(value) = prefs.edit().putBoolean("alarmPushed", value).apply()

    /** Reminder times up to here have been delivered. */
    var handledUntil: Long
        get() = prefs.getLong("handledUntil", 0)
        set(value) = prefs.edit().putLong("handledUntil", value).apply()
}

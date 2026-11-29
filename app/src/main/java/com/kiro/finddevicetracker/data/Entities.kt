package com.kiro.finddevicetracker.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** 设备缓存。 */
@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val key: String,          // 全局唯一键（自有=id；共享=senderId:deviceId）
    val rawId: String,                    // 云端 deviceId
    val name: String,
    val model: String?,
    val deviceType: Int,
    val perDeviceType: String,
    val isShared: Boolean,
    val senderUserId: String,
    val ownerName: String? = null,
    val trackEnabled: Boolean = true,   // 是否记录该设备轨迹
    val notifyEnabled: Boolean = false, // 是否推送该设备的定位/围栏通知
    val updatedAt: Long = System.currentTimeMillis()
)

/** 轨迹点。GCJ02 为云端原始坐标，WGS84 为转换后坐标。 */
@Entity(tableName = "track_points", indices = [Index("deviceId"), Index("time")])
data class TrackPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,   // = Device.key（全局唯一）
    val time: Long,
    val gcjLat: Double,
    val gcjLng: Double,
    val wgsLat: Double,
    val wgsLng: Double,
    val accuracy: Double?,
    val battery: Int?,
    val source: String = "huawei_cloud"
)

/** 地理围栏：圆形，中心为 WGS84 坐标。 */
@Entity(tableName = "geofences")
data class GeofenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val deviceId: String,
    val centerLat: Double,   // WGS84
    val centerLng: Double,
    val radiusMeters: Float,
    val enabled: Boolean = true
)

/** 围栏进出事件记录。 */
@Entity(tableName = "geofence_events", indices = [Index("deviceId"), Index("time")])
data class GeofenceEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val geofenceId: Long,
    val deviceId: String,
    val event: String,   // "enter" / "exit"
    val time: Long
)

// 免打扰时间段
@Entity(tableName = "do_not_disturb_times")
data class DoNotDisturbTime(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    val startHour: Int,      // 0-23
    val startMinute: Int,    // 0-59
    val endHour: Int,        // 0-23
    val endMinute: Int,      // 0-59
    val weekdays: String,    // 逗号分隔的数字，0=周日，1=周一，...6=周六
    val enabled: Boolean = true
)

@Dao
interface TrackerDao {
    // devices
    @Query("SELECT * FROM devices ORDER BY name")
    suspend fun devices(): List<DeviceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDevices(list: List<DeviceEntity>)

    @Query("DELETE FROM devices")
    suspend fun clearDevices()

    @Transaction
    suspend fun replaceDevices(list: List<DeviceEntity>) {
        clearDevices()
        saveDevices(list)
    }

    @Query("UPDATE devices SET trackEnabled = :enabled WHERE key = :key")
    suspend fun setTrackEnabled(key: String, enabled: Boolean)

    @Query("UPDATE devices SET notifyEnabled = :enabled WHERE key = :key")
    suspend fun setNotifyEnabled(key: String, enabled: Boolean)

    @Query("SELECT * FROM devices WHERE trackEnabled = 1")
    suspend fun trackedDevices(): List<DeviceEntity>

    // track points
    @Insert
    suspend fun addPoint(point: TrackPoint)

    @Insert
    suspend fun addPoints(points: List<TrackPoint>)

    @Query("SELECT * FROM track_points WHERE deviceId = :deviceId AND time BETWEEN :from AND :to ORDER BY time")
    suspend fun points(deviceId: String, from: Long, to: Long): List<TrackPoint>

    @Query("SELECT * FROM track_points WHERE deviceId = :deviceId ORDER BY time DESC LIMIT :limit")
    suspend fun latestPoints(deviceId: String, limit: Int): List<TrackPoint>

    @Query("SELECT * FROM track_points WHERE deviceId = :deviceId ORDER BY time DESC LIMIT 1")
    suspend fun lastPoint(deviceId: String): TrackPoint?

    @Query("DELETE FROM track_points WHERE time < :before")
    suspend fun pruneOld(before: Long)

    // geofences
    @Query("SELECT * FROM geofences WHERE enabled = 1")
    suspend fun geofences(): List<GeofenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveGeofence(fence: GeofenceEntity)

    @Query("DELETE FROM geofences WHERE id = :id")
    suspend fun deleteGeofence(id: Long)

    @Insert
    suspend fun addEvent(event: GeofenceEvent)

    @Query("SELECT * FROM geofence_events ORDER BY time DESC LIMIT :limit")
    suspend fun recentEvents(limit: Int): List<GeofenceEvent>

    // do not disturb times
    @Query("SELECT * FROM do_not_disturb_times WHERE deviceId = :deviceId")
    suspend fun doNotDisturbTimes(deviceId: String): List<DoNotDisturbTime>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDoNotDisturbTime(dnd: DoNotDisturbTime)

    @Query("DELETE FROM do_not_disturb_times WHERE id = :id")
    suspend fun deleteDoNotDisturbTime(id: Long)

    @Query("DELETE FROM do_not_disturb_times WHERE deviceId = :deviceId")
    suspend fun deleteAllDoNotDisturbTimes(deviceId: String)
}

@Database(
    entities = [
        DeviceEntity::class, 
        TrackPoint::class, 
        GeofenceEntity::class, 
        GeofenceEvent::class,
        DoNotDisturbTime::class
    ],
    version = 3,
    exportSchema = false
)
abstract class TrackerDatabase : RoomDatabase() {
    abstract fun dao(): TrackerDao

    companion object {
        @Volatile
        private var INSTANCE: TrackerDatabase? = null

        // v1 -> v2：新增两台设备级开关（默认 trackEnabled=1, notifyEnabled=0）
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE devices ADD COLUMN trackEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE devices ADD COLUMN notifyEnabled INTEGER NOT NULL DEFAULT 0")
            }
        }

        // v2 -> v3：新增免打扰时间段表
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE do_not_disturb_times (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        deviceId TEXT NOT NULL,
                        startHour INTEGER NOT NULL,
                        startMinute INTEGER NOT NULL,
                        endHour INTEGER NOT NULL,
                        endMinute INTEGER NOT NULL,
                        weekdays TEXT NOT NULL,
                        enabled INTEGER NOT NULL DEFAULT 1
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX index_do_not_disturb_times_deviceId ON do_not_disturb_times(deviceId)")
            }
        }

        fun get(context: android.content.Context): TrackerDatabase =
            INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    TrackerDatabase::class.java,
                    "fdt_v2.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
            }
    }
}

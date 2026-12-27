package app.sightline.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "pins")
data class PinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val subtitle: String = "",
    val latitude: Double,
    val longitude: Double,
    val elevationM: Double? = null,
    val kind: String = "PIN",
    val isFavorite: Boolean = true,
    val isHome: Boolean = false,
    val visited: Boolean = false,
    val visitedAtMs: Long? = null,
    val notes: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "recents")
data class RecentEntity(
    @PrimaryKey val key: String,
    val name: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val elevationM: Double?,
    val kind: String,
    val usedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "offline_regions")
data class OfflineRegionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusKm: Int,
    val tileCount: Int,
    val placeCount: Int,
    val sizeBytes: Long,
    val downloadedAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface PinDao {
    @Query("SELECT * FROM pins ORDER BY isHome DESC, isFavorite DESC, createdAtMs DESC")
    fun observeAll(): Flow<List<PinEntity>>

    @Query("SELECT * FROM pins ORDER BY isHome DESC, isFavorite DESC, createdAtMs DESC")
    suspend fun getAll(): List<PinEntity>

    @Query("SELECT * FROM pins WHERE isHome = 1 LIMIT 1")
    suspend fun getHome(): PinEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pin: PinEntity): Long

    @Query("UPDATE pins SET isHome = 0, kind = CASE WHEN kind = 'HOME' THEN 'PIN' ELSE kind END")
    suspend fun clearHomeFlag()

    @Query("UPDATE pins SET isHome = 1, isFavorite = 1, kind = 'HOME' WHERE id = :id")
    suspend fun markAsHome(id: Long)

    @androidx.room.Transaction
    suspend fun setHomeAtomic(id: Long) {
        clearHomeFlag()
        markAsHome(id)
    }

    @androidx.room.Transaction
    suspend fun upsertAsHomeAtomic(pin: PinEntity): Long {
        clearHomeFlag()
        return upsert(pin.copy(isHome = true, isFavorite = true, kind = "HOME"))
    }

    @Query("UPDATE pins SET visited = :visited, visitedAtMs = :visitedAtMs WHERE id = :id")
    suspend fun setVisited(id: Long, visited: Boolean, visitedAtMs: Long?)

    @Query("UPDATE pins SET isFavorite = :fav WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean)

    @Query("DELETE FROM pins WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface RecentDao {
    @Query("SELECT * FROM recents ORDER BY usedAtMs DESC LIMIT 20")
    fun observeRecents(): Flow<List<RecentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recent: RecentEntity)

    @Query("DELETE FROM recents")
    suspend fun clearAll()
}

@Dao
interface OfflineRegionDao {
    @Query("SELECT * FROM offline_regions ORDER BY downloadedAtMs DESC")
    fun observeAll(): Flow<List<OfflineRegionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(region: OfflineRegionEntity)

    @Query("DELETE FROM offline_regions WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [PinEntity::class, RecentEntity::class, OfflineRegionEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class SightlineDb : RoomDatabase() {
    abstract fun pinDao(): PinDao
    abstract fun recentDao(): RecentDao
    abstract fun offlineRegionDao(): OfflineRegionDao

    companion object {
        @Volatile
        private var instance: SightlineDb? = null

        fun get(context: Context): SightlineDb =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SightlineDb::class.java,
                    "sightline_v2.db",
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}

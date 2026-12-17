package com.kingsayed.pantrytracker.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "grocery_items")
data class GroceryItem(
    @PrimaryKey val barcode: String,
    val name: String,
    val category: String,
    val quantity: Int,
    val reorderAt: Int,
    val updatedAt: Long
)

@Entity(
    tableName = "stock_events",
    indices = [Index("barcode"), Index("occurredAt")]
)
data class StockEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val barcode: String,
    val delta: Int,
    val occurredAt: Long
)

@Dao
interface PantryDao {
    @Query("SELECT * FROM grocery_items ORDER BY name COLLATE NOCASE")
    fun observeItems(): Flow<List<GroceryItem>>

    @Query(
        "SELECT * FROM grocery_items " +
            "WHERE quantity <= reorderAt " +
            "ORDER BY name COLLATE NOCASE"
    )
    fun observeRestockItems(): Flow<List<GroceryItem>>

    @Query("SELECT * FROM grocery_items WHERE barcode = :barcode LIMIT 1")
    suspend fun findItem(barcode: String): GroceryItem?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItem(item: GroceryItem)

    @Insert
    suspend fun insertEvent(event: StockEvent)

    @Query("UPDATE grocery_items SET quantity = :quantity, updatedAt = :updatedAt WHERE barcode = :barcode")
    suspend fun updateQuantity(barcode: String, quantity: Int, updatedAt: Long)

    @Query("SELECT * FROM stock_events WHERE delta < 0 AND occurredAt >= :since")
    fun observeUsageSince(since: Long): Flow<List<StockEvent>>
}

@Database(
    entities = [GroceryItem::class, StockEvent::class],
    version = 1,
    exportSchema = false
)
abstract class PantryDatabase : RoomDatabase() {
    abstract fun pantryDao(): PantryDao

    companion object {
        @Volatile
        private var instance: PantryDatabase? = null

        fun getInstance(context: Context): PantryDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PantryDatabase::class.java,
                    "pantry-tracker.db"
                ).build().also { instance = it }
            }
    }
}

enum class StockChange {
    UPDATED,
    NOT_FOUND,
    ALREADY_EMPTY
}

class PantryRepository(private val database: PantryDatabase) {
    private val dao = database.pantryDao()

    fun observeItems(): Flow<List<GroceryItem>> = dao.observeItems()

    fun observeRestockItems(): Flow<List<GroceryItem>> = dao.observeRestockItems()

    fun observeUsageSince(since: Long): Flow<List<StockEvent>> = dao.observeUsageSince(since)

    suspend fun findItem(barcode: String): GroceryItem? = dao.findItem(barcode)

    suspend fun addItem(
        barcode: String,
        name: String,
        category: String,
        quantity: Int,
        reorderAt: Int
    ): Boolean {
        require(barcode.isNotBlank())
        require(name.isNotBlank())
        require(quantity >= 0 && reorderAt >= 0)
        val now = System.currentTimeMillis()
        return database.withTransaction {
            if (dao.findItem(barcode) != null) return@withTransaction false
            dao.insertItem(
                GroceryItem(
                    barcode = barcode,
                    name = name.trim(),
                    category = category.trim().ifBlank { "Other" },
                    quantity = quantity,
                    reorderAt = reorderAt,
                    updatedAt = now
                )
            )
            if (quantity > 0) {
                dao.insertEvent(StockEvent(barcode = barcode, delta = quantity, occurredAt = now))
            }
            true
        }
    }

    suspend fun adjustStock(barcode: String, delta: Int): StockChange {
        require(delta == 1 || delta == -1)
        return database.withTransaction {
            val item = dao.findItem(barcode) ?: return@withTransaction StockChange.NOT_FOUND
            if (delta < 0 && item.quantity == 0) {
                return@withTransaction StockChange.ALREADY_EMPTY
            }
            val now = System.currentTimeMillis()
            dao.updateQuantity(barcode, item.quantity + delta, now)
            dao.insertEvent(StockEvent(barcode = barcode, delta = delta, occurredAt = now))
            StockChange.UPDATED
        }
    }
}

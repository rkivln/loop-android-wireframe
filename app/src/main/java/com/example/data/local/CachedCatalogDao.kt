package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface CachedCatalogDao {
    @Query("SELECT * FROM cached_rental_items ORDER BY sortOrder ASC")
    suspend fun getAllOnce(): List<CachedRentalItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CachedRentalItemEntity>)

    @Query("DELETE FROM cached_rental_items")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(items: List<CachedRentalItemEntity>) {
        clearAll()
        if (items.isNotEmpty()) {
            insertAll(items)
        }
    }
}

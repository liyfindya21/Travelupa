package com.example.travelupa

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ImageDao {
    // HAPUS 'suspend' di sini
    @Insert
    fun insert(image: ImageEntity): Long

    // HAPUS 'suspend' di sini juga
    @Query("SELECT * FROM images WHERE id = :imageId")
    fun getImageById(imageId: Long): ImageEntity?

    // Flow memang tidak pakai suspend, jadi ini aman
    @Query("SELECT * FROM images")
    fun getAllImages(): Flow<List<ImageEntity>>

    // HAPUS 'suspend' di sini (Penyebab error yang sekarang)
    @Delete
    fun delete(image: ImageEntity)
}
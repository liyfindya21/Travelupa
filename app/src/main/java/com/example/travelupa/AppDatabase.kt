package com.example.travelupa

import androidx.room.Database
import androidx.room.RoomDatabase

// PERHATIKAN BAGIAN DALAM KURUNG SIKU []
@Database(entities = [ImageEntity::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun imageDao(): ImageDao
}
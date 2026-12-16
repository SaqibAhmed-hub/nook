package com.nook.chat.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ConversationEntity::class, MessageEntity::class, ResponseCacheEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class NookDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun responseCacheDao(): ResponseCacheDao

    companion object {
        fun build(context: Context): NookDatabase =
            Room.databaseBuilder(context, NookDatabase::class.java, "nook.db").build()
    }
}

package com.courier.helper.data

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** 安卓：用系统自带的 SQLite，数据库文件和以前的版本一样（courier.db），升级不丢数据 */
fun AppDatabase.Companion.create(context: Context, name: String = "courier.db"): AppDatabase =
    Room.databaseBuilder(context, AppDatabase::class.java, name)
        .addMigrations(
            *AppDatabase.MIGRATIONS.map { (from, to, sqls) ->
                  object : Migration(from, to) {
                    override fun migrate(db: SupportSQLiteDatabase) = sqls.forEach(db::execSQL)
                  }
                }
                .toTypedArray())
        .build()

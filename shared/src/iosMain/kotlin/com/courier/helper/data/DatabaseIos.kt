package com.courier.helper.data

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

/** iOS：数据库放在 APP 的 Documents 目录，用 APP 自带的 SQLite */
fun AppDatabase.Companion.create(name: String = "courier.db"): AppDatabase {
  val dir = NSFileManager.defaultManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as platform.Foundation.NSURL
  val path = requireNotNull(dir.path) + "/" + name
  return Room.databaseBuilder<AppDatabase>(name = path)
      .setDriver(BundledSQLiteDriver())
      .setQueryCoroutineContext(Dispatchers.IO)
      .addMigrations(*iosMigrations())
      .build()
}

/** 升级语句包成 Room 的 Migration（iOS 用连接执行） */
internal fun iosMigrations(): Array<Migration> =
    AppDatabase.MIGRATIONS.map { (from, to, sqls) ->
          object : Migration(from, to) {
            override fun migrate(connection: SQLiteConnection) = sqls.forEach(connection::execSQL)
          }
        }
        .toTypedArray()

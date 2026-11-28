package com.courier.helper.data

import android.content.Context
import android.content.SharedPreferences

/** 安卓：存在 SharedPreferences（文件名 settings，和以前的版本一样，升级不丢设置） */
class SharedPrefsStore(private val sp: SharedPreferences) : KeyValueStore {
  constructor(context: Context, name: String = "settings") : this(context.getSharedPreferences(name, Context.MODE_PRIVATE))

  override fun getString(key: String, def: String?): String? = sp.getString(key, def)

  override fun getBoolean(key: String, def: Boolean) = sp.getBoolean(key, def)

  override fun getInt(key: String, def: Int) = sp.getInt(key, def)

  override fun getLong(key: String, def: Long) = sp.getLong(key, def)

  override fun getFloat(key: String, def: Float) = sp.getFloat(key, def)

  override fun edit(block: KeyValueStore.Editor.() -> Unit) {
    val e = sp.edit()
    object : KeyValueStore.Editor {
          override fun putString(key: String, value: String) {
            e.putString(key, value)
          }

          override fun putBoolean(key: String, value: Boolean) {
            e.putBoolean(key, value)
          }

          override fun putInt(key: String, value: Int) {
            e.putInt(key, value)
          }

          override fun putLong(key: String, value: Long) {
            e.putLong(key, value)
          }

          override fun putFloat(key: String, value: Float) {
            e.putFloat(key, value)
          }

          override fun remove(key: String) {
            e.remove(key)
          }
        }
        .block()
    e.apply()
  }
}

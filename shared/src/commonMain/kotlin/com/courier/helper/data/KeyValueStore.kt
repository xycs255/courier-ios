package com.courier.helper.data

/** 键值存储（设置项）：安卓 SharedPreferences、iOS NSUserDefaults 各实现一份 */
interface KeyValueStore {
  fun getString(key: String, def: String?): String?

  fun getBoolean(key: String, def: Boolean): Boolean

  fun getInt(key: String, def: Int): Int

  fun getLong(key: String, def: Long): Long

  fun getFloat(key: String, def: Float): Float

  /** 一次写入几项（安卓异步落盘，和 SharedPreferences.edit { } 一样） */
  fun edit(block: Editor.() -> Unit)

  interface Editor {
    fun putString(key: String, value: String)

    fun putBoolean(key: String, value: Boolean)

    fun putInt(key: String, value: Int)

    fun putLong(key: String, value: Long)

    fun putFloat(key: String, value: Float)

    fun remove(key: String)
  }
}

/** 内存里的键值存储（测试用） */
class MemoryKeyValueStore : KeyValueStore {
  private val m = mutableMapOf<String, Any>()

  override fun getString(key: String, def: String?) = m[key] as? String ?: def

  override fun getBoolean(key: String, def: Boolean) = m[key] as? Boolean ?: def

  override fun getInt(key: String, def: Int) = m[key] as? Int ?: def

  override fun getLong(key: String, def: Long) = m[key] as? Long ?: def

  override fun getFloat(key: String, def: Float) = m[key] as? Float ?: def

  override fun edit(block: KeyValueStore.Editor.() -> Unit) {
    object : KeyValueStore.Editor {
          override fun putString(key: String, value: String) {
            m[key] = value
          }

          override fun putBoolean(key: String, value: Boolean) {
            m[key] = value
          }

          override fun putInt(key: String, value: Int) {
            m[key] = value
          }

          override fun putLong(key: String, value: Long) {
            m[key] = value
          }

          override fun putFloat(key: String, value: Float) {
            m[key] = value
          }

          override fun remove(key: String) {
            m.remove(key)
          }
        }
        .block()
  }
}

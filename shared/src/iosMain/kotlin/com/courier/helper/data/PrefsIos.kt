package com.courier.helper.data

import platform.Foundation.NSUserDefaults

/** iOS：存在 NSUserDefaults（APP 私有，卸载即清除） */
class UserDefaultsStore(private val d: NSUserDefaults = NSUserDefaults.standardUserDefaults) : KeyValueStore {
  private fun has(key: String) = d.objectForKey(key) != null

  override fun getString(key: String, def: String?): String? = d.stringForKey(key) ?: def

  override fun getBoolean(key: String, def: Boolean) = if (has(key)) d.boolForKey(key) else def

  override fun getInt(key: String, def: Int) = if (has(key)) d.integerForKey(key).toInt() else def

  override fun getLong(key: String, def: Long) = if (has(key)) d.integerForKey(key) else def

  override fun getFloat(key: String, def: Float) = if (has(key)) d.floatForKey(key) else def

  override fun edit(block: KeyValueStore.Editor.() -> Unit) {
    object : KeyValueStore.Editor {
          override fun putString(key: String, value: String) = d.setObject(value, key)

          override fun putBoolean(key: String, value: Boolean) = d.setBool(value, key)

          override fun putInt(key: String, value: Int) = d.setInteger(value.toLong(), key)

          override fun putLong(key: String, value: Long) = d.setInteger(value, key)

          override fun putFloat(key: String, value: Float) = d.setFloat(value, key)

          override fun remove(key: String) = d.removeObjectForKey(key)
        }
        .block()
  }
}

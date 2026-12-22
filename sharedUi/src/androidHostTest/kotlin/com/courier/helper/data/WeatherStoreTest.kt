package com.courier.helper.data

import com.courier.helper.logic.Weather
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 天气刷新：失败要留下原因，查询挂住时要超时放锁（iOS 上高德回调不来过），成功清掉错误 */
class WeatherStoreTest {
  private fun prefs() = Prefs(MemoryKeyValueStore()).also { it.amapKey = "TEST-KEY" }

  private fun report() = Weather.Report("测试区", Weather.Live("晴", 20, "东", "3", "50"), emptyList(), System.currentTimeMillis(), "")

  @Test
  fun failureKeepsReasonAndSuccessClearsIt() = runBlocking {
    var fail = true
    val store = WeatherStore(prefs(), fetch = { if (fail) throw IllegalStateException("高德 Key 不对（10009）") else report() })
    store.refresh(force = true)
    assertNull(store.report)
    assertEquals("高德 Key 不对（10009）", store.error)
    assertFalse(store.loading)
    fail = false
    store.refresh(force = true)
    assertNotNull(store.report)
    assertNull(store.error)
  }

  @Test
  fun noPlaceIsReported() = runBlocking {
    val store = WeatherStore(prefs(), fetch = { null })
    store.refresh(force = true)
    assertNull(store.report)
    assertEquals(WeatherStore.NO_PLACE, store.error)
  }

  @Test
  fun hungFetchTimesOutAndReleasesTheLock() = runBlocking {
    var hang = true
    val store = WeatherStore(prefs(), fetch = { if (hang) awaitCancellation() else report() }, timeoutMs = 150)
    store.refresh(force = true)
    assertFalse(store.loading, "超时后不能一直显示正在刷新")
    assertNotNull(store.error)
    assertNull(store.report)
    // 锁放开了：下一次刷新能成功
    hang = false
    store.refresh(force = true)
    assertNotNull(store.report)
    assertNull(store.error)
  }

  @Test
  fun cancellationIsNotAnError() = runBlocking {
    val store = WeatherStore(prefs(), fetch = { throw CancellationException("离开页面") })
    var cancelled = false
    try {
      store.refresh(force = true)
    } catch (e: CancellationException) {
      cancelled = true
    }
    assertTrue(cancelled)
    assertNull(store.error)
    assertFalse(store.loading)
  }

  @Test
  fun innerTimeoutIsAFailureNotACancellation() = runBlocking {
    // 安卓高德查询自己有 20 秒超时，抛 TimeoutCancellationException（是 CancellationException 的子类）：要当失败记下原因
    val store = WeatherStore(prefs(), fetch = { withTimeout(10) { awaitCancellation() } })
    store.refresh(force = true)
    assertEquals(WeatherStore.TIMEOUT_MSG, store.error)
    assertFalse(store.loading)
  }

  @Test
  fun missingKeyDoesNothing() = runBlocking {
    val store = WeatherStore(Prefs(MemoryKeyValueStore()), fetch = { throw IllegalStateException("不该被调用") })
    store.refresh(force = true)
    assertNull(store.error)
  }
}

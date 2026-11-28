package com.courier.helper.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** 放卡住的网络请求的地方：超时后请求在这里自己结束，不拖住调用方 */
private val detached = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * 真正按时返回的超时。
 *
 * `withTimeout` 只能在挂起点取消；阻塞的网络读写（HttpURLConnection、高德 SDK 的同步接口）卡住时，
 * 它要等阻塞调用自己返回才会生效。这里把工作放到独立的协程里，调用方只等 [ms] 毫秒，
 * 到点就抛出 [kotlinx.coroutines.TimeoutCancellationException]；后台那次请求随后自行结束、结果丢弃。
 */
suspend fun <T> hardTimeout(ms: Long, block: suspend () -> T): T {
  val job = detached.async { block() }
  try {
    // 在后台线程上计时：始终按真实时间算（不受界面测试的虚拟时钟影响）
    return withContext(Dispatchers.Default) { withTimeout(ms) { job.await() } }
  } catch (e: Throwable) {
    job.cancel()
    throw e
  }
}

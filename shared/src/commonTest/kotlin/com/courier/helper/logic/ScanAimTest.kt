package com.courier.helper.logic

import com.courier.helper.logic.ScanAim.Problem
import com.courier.helper.logic.ScanAim.Pt
import com.courier.helper.logic.ScanAim.Verdict
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.math.cos
import kotlin.math.sin

class ScanAimTest {
  private val w = 1080
  private val h = 1920

  /** 中心 (cx, cy)、宽 bw、高 bh、旋转 deg 的条码四角 */
  private fun box(cx: Double = 540.0, cy: Double = 700.0, bw: Double = 600.0, bh: Double = 120.0, deg: Double = 0.0): List<Pt> {
    val r = deg * kotlin.math.PI / 180
    return listOf(-bw / 2 to -bh / 2, bw / 2 to -bh / 2, bw / 2 to bh / 2, -bw / 2 to bh / 2).map { (x, y) -> Pt(cx + x * cos(r) - y * sin(r), cy + x * sin(r) + y * cos(r)) }
  }

  @Test
  fun problems() {
    val a = ScanAim()
    assertEquals(Problem.TILTED, a.problemOf(box(deg = 25.0), w, h))
    assertEquals(null, a.problemOf(box(deg = 6.0), w, h))
    // 倒着拿（180°）也算正
    assertEquals(null, a.problemOf(box(deg = 178.0), w, h))
    assertEquals(Problem.TOO_SMALL, a.problemOf(box(bw = 200.0), w, h))
    assertEquals(Problem.TOO_LARGE, a.problemOf(box(bw = 1000.0), w, h))
    assertEquals(Problem.OFF_CENTER, a.problemOf(box(cx = 900.0, bw = 340.0), w, h))
  }

  @Test
  fun waitsUntilSteadyThenGo() {
    val a = ScanAim()
    assertEquals(Verdict.Hold(0f), a.judge("SF1", box(), w, h, 0))
    assertTrue(a.judge("SF1", box(cx = 545.0), w, h, 200) is Verdict.Hold)
    // 手一晃（移动超过 4%）重新计时
    assertEquals(Verdict.Hold(0f), a.judge("SF1", box(cx = 640.0), w, h, 300))
    assertTrue(a.judge("SF1", box(cx = 640.0), w, h, 600) is Verdict.Hold)
    assertEquals(Verdict.Go, a.judge("SF1", box(cx = 642.0), w, h, 820))
  }

  @Test
  fun tiltedNeverShoots() {
    val a = ScanAim()
    repeat(10) { i -> assertEquals(Verdict.Adjust(Problem.TILTED), a.judge("SF1", box(deg = 20.0), w, h, i * 100L)) }
  }
}

package com.courier.helper.logic

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class RoutePlannerTest {
  @Test
  fun haversineOneDegreeLatitude() {
    val d = RoutePlanner.haversine(GeoPoint(30.0, 120.0), GeoPoint(31.0, 120.0))
    assertEquals(111195.0, d, 200.0)
  }

  @Test
  fun emptyAndSingle() {
    assertEquals(emptyList<Int>(), RoutePlanner.plan(GeoPoint(0.0, 0.0), emptyList()).order)
    assertEquals(listOf(0), RoutePlanner.plan(GeoPoint(0.0, 0.0), listOf(GeoPoint(1.0, 1.0))).order)
  }

  @Test
  fun pointsOnLineVisitedInOrder() {
    val pts = listOf(5, 1, 4, 2, 3).map { GeoPoint(30.0, 120.0 + it * 0.01) }
    val order = RoutePlanner.plan(GeoPoint(30.0, 120.0), pts).order
    assertEquals(listOf(1, 3, 4, 2, 0), order)
  }

  @Test
  fun randomPointsPermutationAndMuchShorterThanNaive() {
    val rnd = kotlin.random.Random(7)
    val start = GeoPoint(30.25, 120.15)
    val pts = List(60) { GeoPoint(30.2 + rnd.nextDouble() * 0.1, 120.1 + rnd.nextDouble() * 0.1) }
    val plan = RoutePlanner.plan(start, pts)
    assertEquals(pts.indices.toList(), plan.order.sorted())
    val m = RoutePlanner.haversineMatrix(listOf(start) + pts)
    val naive = RoutePlanner.pathLength((0..pts.size).toList(), m)
    assertTrue(plan.distance < naive * 0.5, "${plan.distance} vs $naive")
  }

  @Test
  fun usesAsymmetricMatrix() {
    val m = arrayOf(doubleArrayOf(0.0, 100.0, 1.0), doubleArrayOf(100.0, 0.0, 100.0), doubleArrayOf(100.0, 1.0, 0.0))
    val p = GeoPoint(0.0, 0.0)
    val plan = RoutePlanner.plan(p, listOf(p, p), m)
    assertEquals(listOf(1, 0), plan.order)
    assertEquals(2.0, plan.distance, 1e-9)
  }

  /** 全排列找最短开放路径（只用于小规模验证） */
  private fun bruteForce(start: GeoPoint, pts: List<GeoPoint>): Double {
    val m = RoutePlanner.haversineMatrix(listOf(start) + pts)
    var best = Double.MAX_VALUE
    fun go(path: MutableList<Int>, left: MutableSet<Int>, len: Double) {
      if (len >= best) return
      if (left.isEmpty()) {
        best = len
        return
      }
      for (j in left.toList()) {
        left.remove(j)
        path += j
        go(path, left, len + m[path[path.size - 2]][j])
        path.removeAt(path.size - 1)
        left.add(j)
      }
    }
    go(mutableListOf(0), (1..pts.size).toMutableSet(), 0.0)
    return best
  }

  @Test
  fun matchesOptimumOnSmallSets() {
    val rnd = kotlin.random.Random(11)
    repeat(25) {
      val start = GeoPoint(23.13, 113.32)
      val pts = List(8) { GeoPoint(23.08 + rnd.nextDouble() * 0.1, 113.22 + rnd.nextDouble() * 0.15) }
      val got = RoutePlanner.plan(start, pts).distance
      val opt = bruteForce(start, pts)
      // 允许 1% 以内（局部优化不保证全局最优，但几乎都能找到）
      assertTrue(got <= opt * 1.01, "got $got opt $opt")
    }
  }

  @Test
  fun clustersAreNotRevisited() {
    // 起点在东边；东、北、西三片各 10 单：应该一片送完再去下一片，不会送到一半又绕回来
    val rnd = kotlin.random.Random(3)
    val start = GeoPoint(23.135, 113.38)
    fun cluster(lat: Double, lng: Double) = List(10) { GeoPoint(lat + (rnd.nextDouble() - 0.5) * 0.01, lng + (rnd.nextDouble() - 0.5) * 0.01) }
    val east = cluster(23.13, 113.33)
    val north = cluster(23.16, 113.29)
    val west = cluster(23.13, 113.25)
    val pts = (east + north + west).shuffled(rnd)
    val order = RoutePlanner.plan(start, pts).order
    val tag = order.map { i -> when (pts[i]) { in east -> 'E'; in north -> 'N'; else -> 'W' } }.joinToString("")
    // 每一片在顺序里是连续的一段
    val runs = tag.zipWithNext().count { (a, b) -> a != b } + 1
    assertEquals(3, runs, "顺序：$tag")
    assertEquals('E', tag.first())
  }
}

package com.courier.helper.logic

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lng: Double)

data class RoutePlan(
    /** 派送点在输入列表中的下标，按派送先后排列 */
    val order: List<Int>,
    /** 总距离（米） */
    val distance: Double,
)

/**
 * 派送顺序规划（开放路径 TSP：从起点出发经过所有点，不要求回到起点）。
 * 算法：多起点最近邻构造 + 2-opt / Or-opt 局部优化。几十个点在手机上毫秒级完成。
 */
object RoutePlanner {
  private const val EARTH_R = 6371000.0

  /** 两点球面距离（米） */
  fun haversine(a: GeoPoint, b: GeoPoint): Double {
    val dLat = rad(b.lat - a.lat)
    val dLng = rad(b.lng - a.lng)
    val s = sin(dLat / 2).let { it * it } +
        cos(rad(a.lat)) * cos(rad(b.lat)) * sin(dLng / 2).let { it * it }
    return 2 * EARTH_R * asin(sqrt(s))
  }

  fun haversineMatrix(nodes: List<GeoPoint>): Array<DoubleArray> =
      Array(nodes.size) { i -> DoubleArray(nodes.size) { j -> if (i == j) 0.0 else haversine(nodes[i], nodes[j]) } }

  fun pathLength(path: List<Int>, m: Array<DoubleArray>): Double {
    var s = 0.0
    for (i in 0 until path.size - 1) s += m[path[i]][path[i + 1]]
    return s
  }

  /** 2-opt：反转一段子路径，变短就接受。全量重算段长，兼容非对称的真实道路距离。 */
  private fun twoOpt(start: List<Int>, m: Array<DoubleArray>, maxRounds: Int): List<Int> {
    var best = start.toMutableList()
    var bestLen = pathLength(best, m)
    var improved = true
    var rounds = 0
    while (improved && rounds < maxRounds) {
      improved = false
      rounds++
      for (i in 1 until best.size - 1) {
        for (k in i + 1 until best.size) {
          val cand = ArrayList<Int>(best.size)
          cand.addAll(best.subList(0, i))
          cand.addAll(best.subList(i, k + 1).asReversed())
          cand.addAll(best.subList(k + 1, best.size))
          val len = pathLength(cand, m)
          if (len + 1e-6 < bestLen) {
            best = cand
            bestLen = len
            improved = true
          }
        }
      }
    }
    return best
  }

  /** 从起点先去 [first]，之后每次去离当前最近的没去过的点 */
  private fun nearestFrom(first: Int, m: Array<DoubleArray>): MutableList<Int> {
    val n = m.size
    val visited = BooleanArray(n)
    val path = mutableListOf(0, first)
    visited[0] = true
    visited[first] = true
    repeat(n - 2) {
      val cur = path.last()
      var best = -1
      var bestD = Double.MAX_VALUE
      for (j in 1 until n) if (!visited[j] && m[cur][j] < bestD) {
        bestD = m[cur][j]
        best = j
      }
      visited[best] = true
      path += best
    }
    return path
  }

  /**
   * Or-opt：把连续 1～3 站整段挪到别的位置（可以倒过来接），变短就接受。
   * 2-opt 只会「反转一段」，处理不了「这一两站排错了位置」，两个配合才不容易卡在绕路的顺序上。
   */
  private fun orOpt(start: List<Int>, m: Array<DoubleArray>, maxRounds: Int): List<Int> {
    var best = start.toMutableList()
    var bestLen = pathLength(best, m)
    var improved = true
    var rounds = 0
    while (improved && rounds < maxRounds) {
      improved = false
      rounds++
      for (len in 1..3) {
        var i = 1
        while (i + len <= best.size) {
          val seg = best.subList(i, i + len).toList()
          val rest = (best.subList(0, i) + best.subList(i + len, best.size)).toMutableList()
          var moved = false
          for (pos in 1..rest.size) {
            if (pos == i) continue
            for (rev in listOf(false, true)) {
              val cand = ArrayList<Int>(best.size)
              cand.addAll(rest.subList(0, pos))
              cand.addAll(if (rev) seg.asReversed() else seg)
              cand.addAll(rest.subList(pos, rest.size))
              val l = pathLength(cand, m)
              if (l + 1e-6 < bestLen) {
                best = cand
                bestLen = l
                improved = true
                moved = true
                break
              }
            }
            if (moved) break
          }
          if (!moved) i++
        }
      }
    }
    return best
  }

  /** 2-opt 和 Or-opt 交替做，直到都改不动 */
  private fun improve(start: List<Int>, m: Array<DoubleArray>, big: Boolean): List<Int> {
    var p = start
    var len = pathLength(p, m)
    repeat(if (big) 2 else 6) {
      p = orOpt(twoOpt(p, m, if (big) 3 else 50), m, if (big) 2 else 20)
      val l = pathLength(p, m)
      if (l + 1e-6 >= len) return p
      len = l
    }
    return p
  }

  /**
   * 规划派送顺序：总路程尽量短（单与单之间都走最近的）。
   * 先按「每次去最近的下一站」排出几条候选（第一站分别取离起点最近的几个），
   * 再用 2-opt + Or-opt 优化，取总路程最短的。
   * @param matrix 可选的 (n+1)x(n+1) 真实距离矩阵，0 号为起点；为空或尺寸不符时用直线距离
   */
  fun plan(start: GeoPoint, points: List<GeoPoint>, matrix: Array<DoubleArray>? = null): RoutePlan {
    if (points.isEmpty()) return RoutePlan(emptyList(), 0.0)
    val nodes = listOf(start) + points
    val m = if (matrix != null && matrix.size == nodes.size) matrix else haversineMatrix(nodes)
    val big = points.size > 150
    val firsts = (1 until nodes.size).sortedBy { m[0][it] }.take(if (big) 1 else minOf(10, points.size))
    var best = firsts.map { improve(nearestFrom(it, m), m, big) }.minBy { pathLength(it, m) }
    // 再随机打乱几段（double-bridge）重新优化，跳出「局部最好」；固定种子，同样的单子每次排出同样的顺序
    if (!big && points.size >= 4) {
      val rnd = JavaRandom(42)
      var bestLen = pathLength(best, m)
      repeat(if (points.size > 60) 10 else 40) {
        val cand = improve(doubleBridge(best, rnd), m, false)
        val l = pathLength(cand, m)
        if (l + 1e-6 < bestLen) {
          best = cand
          bestLen = l
        }
      }
    }
    return RoutePlan(order = best.drop(1).map { it - 1 }, distance = pathLength(best, m))
  }

  /** 把路径（起点不动）切成 A|B|C|D 四段，换成 A|C|B|D */
  private fun doubleBridge(path: List<Int>, rnd: JavaRandom): List<Int> {
    val n = path.size
    val cuts = rnd.shuffled((1 until n).toList()).take(3).sorted()
    val (a, b, c) = cuts
    return path.subList(0, a) + path.subList(b, c) + path.subList(a, b) + path.subList(c, n)
  }
}

private fun rad(d: Double): Double = d * kotlin.math.PI / 180

private fun deg(r: Double): Double = r * 180 / kotlin.math.PI

/**
 * 和 java.util.Random 完全一样的随机数（48 位线性同余），以及 Collections.shuffle 的打乱方式：
 * 安卓、iOS 上同样的单子排出同样的顺序，也和以前版本排的一样。
 */
internal class JavaRandom(seed: Long) {
  private var s = (seed xor 0x5DEECE66DL) and ((1L shl 48) - 1)

  private fun next(bits: Int): Int {
    s = (s * 0x5DEECE66DL + 0xBL) and ((1L shl 48) - 1)
    return (s ushr (48 - bits)).toInt()
  }

  fun nextInt(bound: Int): Int {
    require(bound > 0)
    if (bound and -bound == bound) return ((bound.toLong() * next(31).toLong()) shr 31).toInt()
    var bits: Int
    var v: Int
    do {
      bits = next(31)
      v = bits % bound
    } while (bits - v + (bound - 1) < 0)
    return v
  }

  fun <T> shuffled(list: List<T>): List<T> {
    val a = list.toMutableList()
    for (i in a.size downTo 2) {
      val j = nextInt(i)
      val t = a[i - 1]
      a[i - 1] = a[j]
      a[j] = t
    }
    return a
  }
}

package com.courier.helper.logic

/**
 * 首页天气（样稿 ㊻–㊿）：把高德天气（实时 + 4 天预报）变成首页顶部要显示的东西——
 * 背景画哪种天气、天气条写什么、要不要提示派件注意事项。只做计算，不联网。
 */
object Weather {
  /** 背景场景 */
  enum class Kind {
    SUNNY,
    CLOUDY,
    OVERCAST,
    RAIN,
    STORM,
    WIND,
    HOT,
    COLD,
    SNOW,
    FOG,
  }

  /** 提示的语气（对应首页语义色） */
  enum class Level {
    INFO,
    WARN,
    DANGER,
  }

  /** 派件提示：[short] 显示在首页天气条旁边，[detail] 显示在天气详情里 */
  data class Hint(val short: String, val detail: String, val level: Level)

  /** 实时天气 */
  data class Live(val weather: String, val temp: Int?, val windDir: String = "", val windPower: String = "", val humidity: String = "")

  /** 某一天的预报，[date] 是 yyyy-MM-dd */
  data class Day(
      val date: String,
      val dayWeather: String,
      val nightWeather: String,
      val high: Int?,
      val low: Int?,
      val windDir: String = "",
      val windPower: String = "",
  )

  /** 一次查询的结果，[fetchedAt] 是本机拿到结果的时间，[reportTime] 是高德的发布时间 */
  data class Report(val place: String, val live: Live?, val days: List<Day>, val fetchedAt: Long, val reportTime: String = "")

  /** 首页顶部要显示的样子 */
  data class View(
      val kind: Kind,
      /** 天气条：「晴 26° · 今天 22~30°」/「明天 多云 18~25°」 */
      val text: String,
      /** 收起时只留温度：「26°」/「18~25°」 */
      val short: String,
      val hint: Hint?,
  )

  /** 30 分钟内不重复请求 */
  const val REFRESH_MS = 30 * 60_000L

  /** 超过 6 小时的结果不再显示 */
  const val STALE_MS = 6 * 3_600_000L

  fun needsRefresh(r: Report?, now: Long): Boolean = r == null || now - r.fetchedAt >= REFRESH_MS || now < r.fetchedAt

  fun fresh(r: Report?, now: Long): Boolean = r != null && now - r.fetchedAt < STALE_MS && now >= r.fetchedAt - 60_000

  /** 高德天气现象文字 → 场景 */
  fun kindOf(text: String): Kind {
    val t = text.trim()
    return when {
      t.isEmpty() -> Kind.CLOUDY
      "雷" in t || "暴雨" in t || "冰雹" in t || "龙卷" in t -> Kind.STORM
      "雪" in t || "冻雨" in t -> Kind.SNOW
      "雨" in t -> Kind.RAIN
      "雾" in t || "霾" in t || "沙" in t || "尘" in t -> Kind.FOG
      "强风" in t || "劲风" in t || "疾风" in t || "大风" in t || "烈风" in t || "风暴" in t || "狂爆风" in t || "飓风" in t -> Kind.WIND
      "阴" in t -> Kind.OVERCAST
      "云" in t -> Kind.CLOUDY
      "晴" in t || "平静" in t -> Kind.SUNNY
      "热" in t -> Kind.HOT
      "冷" in t -> Kind.COLD
      else -> Kind.CLOUDY
    }
  }

  /** 风力文字里的级数（取上限）：「≤3」→3、「4-5」→5、「6」→6，看不懂返回 null */
  fun windLevel(power: String): Int? = Regex("\\d+").findAll(power).mapNotNull { it.value.toIntOrNull() }.maxOrNull()

  private fun severity(k: Kind): Int =
      when (k) {
        Kind.STORM -> 6
        Kind.SNOW -> 5
        Kind.RAIN -> 4
        Kind.FOG -> 3
        Kind.WIND -> 2
        Kind.OVERCAST -> 1
        else -> 0
      }

  /**
   * 第 [date] 天的样子；[today] 是今天的日期。今天用实时天气 + 今天的预报，其他天用那天的预报。
   * 没有那天的数据（太远、已经过去）返回 null。
   */
  fun view(r: Report, date: String, today: String): View? {
    val day = r.days.firstOrNull { it.date == date }
    val isToday = date == today
    val live = r.live.takeIf { isToday }
    if (day == null && live == null) return null
    val dayName = if (isToday) "今天" else Dates.label(date)

    // 当天预报里白天、夜里更要紧的那个
    val forecastKinds = listOfNotNull(day?.dayWeather, day?.nightWeather).filter { it.isNotBlank() }.map(::kindOf)
    val worstForecast = forecastKinds.maxByOrNull(::severity)
    val baseText = live?.weather?.takeIf { it.isNotBlank() } ?: day?.dayWeather?.takeIf { it.isNotBlank() } ?: day?.nightWeather.orEmpty()
    var kind = kindOf(baseText)
    // 明天、后天：白天晴夜里有雨，背景按有雨画；今天按现在的实际天气画（提示仍看今天的预报）
    if (live == null && worstForecast != null && severity(worstForecast) >= severity(Kind.RAIN) && severity(worstForecast) > severity(kind)) kind = worstForecast

    val high = day?.high
    val low = day?.low
    val wind = maxOf(windLevel(live?.windPower.orEmpty()) ?: 0, windLevel(day?.windPower.orEmpty()) ?: 0)
    val calm = kind == Kind.SUNNY || kind == Kind.CLOUDY || kind == Kind.OVERCAST
    if (calm && wind >= 6) kind = Kind.WIND
    else if (calm && high != null && high >= 35) kind = Kind.HOT
    else if (calm && low != null && low <= 5) kind = Kind.COLD

    val range = if (high != null && low != null) "${low}~${high}°" else (high ?: low)?.let { "$it°" }.orEmpty()
    val text: String
    val short: String
    if (live != null) {
      val now = live.temp?.let { "$it°" }.orEmpty()
      text = listOf("${live.weather} $now".trim(), if (range.isNotEmpty()) "今天 $range" else "").filter { it.isNotEmpty() }.joinToString(" · ")
      short = now.ifEmpty { range }
    } else {
      val w = day!!.dayWeather.ifBlank { day.nightWeather }
      text = "$dayName $w $range".trim()
      short = range
    }
    return View(kind, text, short, hint(kind, forecastKinds + listOfNotNull(live?.weather?.let(::kindOf)), baseText + day?.dayWeather.orEmpty() + day?.nightWeather.orEmpty(), high, low, wind, dayName))
  }

  /** 只提示最要紧的一条；普通天气不提示 */
  private fun hint(kind: Kind, kinds: List<Kind>, words: String, high: Int?, low: Int?, wind: Int, dayName: String): Hint? {
    val all = kinds + kind
    return when {
      "暴雨" in words ->
          Hint("暴雨，路上积水，电动车慢行", "雨很大：快件全部套防水袋，面单朝里；积水路段绕开走，别涉水，刹车提前。", Level.DANGER)
      Kind.STORM in all ->
          Hint("雷阵雨，别在树下、空旷处躲雨", "打雷时找楼里、地下车库躲一躲，别站在大树、广告牌下；快件先套好防水袋。", Level.DANGER)
      Kind.SNOW in all -> Hint("有雪，路面湿滑，慢行", "路面结冰容易滑倒：车速放慢，转弯、刹车提前；快件套好防水袋。", Level.WARN)
      Kind.RAIN in all ->
          Hint(
              if (dayName == "今天") "今天有雨，记得给快件套防水袋" else "${dayName}有雨，备好防水袋",
              "出门前备好防水袋和雨衣，快件套好、面单朝里；雨天路滑，刹车提前，楼道里别急着跑。",
              Level.INFO)
      wind >= 6 || Kind.WIND in all -> Hint("风大，骑车注意侧风，包裹绑牢", "风力 ${wind.coerceAtLeast(6)} 级左右：车上的包裹用绳子绑牢，轻的放下面；过桥、路口注意侧风。", Level.WARN)
      high != null && high >= 35 -> Hint("高温，注意防暑多喝水", "午后最热，尽量把远的件放上午送；随身带水，电动车别长时间暴晒。", Level.WARN)
      Kind.FOG in all ->
          if ("霾" in words || "沙" in words || "尘" in words) Hint("空气差，戴好口罩", "能见度低、空气差：戴好口罩，骑车开灯慢行。", Level.WARN)
          else Hint("有雾，能见度低，慢行开灯", "雾大看不清：骑车开灯、放慢，路口多看两眼。", Level.WARN)
      low != null && low <= 5 -> Hint("天冷，注意保暖，手机掉电快", "冷天手机掉电快，带上充电宝；手套、护膝备好，早上路面可能结霜。", Level.INFO)
      else -> null
    }
  }

  /** 天气详情里一天一行的场景（看白天，夜里有雨雪雷时按夜里） */
  fun dayKind(d: Day): Kind {
    val k = listOf(d.dayWeather, d.nightWeather).filter { it.isNotBlank() }.map(::kindOf).maxByOrNull(::severity) ?: Kind.CLOUDY
    return if ((k == Kind.SUNNY || k == Kind.CLOUDY) && d.high != null && d.high >= 35) Kind.HOT else k
  }

  /** 详情里每天后面的小标签 */
  fun dayTag(d: Day): Pair<String, Level>? {
    val words = d.dayWeather + d.nightWeather
    return when {
      "暴雨" in words || "雷" in words -> "雷雨" to Level.DANGER
      "雪" in words -> "有雪" to Level.WARN
      "雨" in words -> "有雨" to Level.INFO
      (windLevel(d.windPower) ?: 0) >= 6 -> "大风" to Level.WARN
      d.high != null && d.high >= 35 -> "高温" to Level.WARN
      d.low != null && d.low <= 5 -> "寒冷" to Level.INFO
      else -> null
    }
  }
}

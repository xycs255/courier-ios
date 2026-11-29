package com.courier.helper.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.savedstate.read
import com.courier.helper.Routes

private fun NavBackStackEntry.str(key: String): String? = arguments?.read { if (contains(key)) getStringOrNull(key) else null }

private fun NavBackStackEntry.bool(key: String): Boolean = arguments?.read { if (contains(key)) getBooleanOrNull(key) else null } ?: false

private fun NavBackStackEntry.long(key: String): Long = arguments?.read { if (contains(key)) getLongOrNull(key) else null } ?: 0L

/**
 * 整个 APP 的页面导航（安卓、iOS 共用）。
 * [startScan] 引导最后一步「开始扫码登记」：进首页后直接打开扫码；
 * [swipeBack] 横移返回手势（安卓自己实现，iOS 不用）；[extra] 只有某个平台才有的页面（安卓的捐赠页）。
 */
@Composable
fun AppNav(
    startScan: Boolean = false,
    onStarted: () -> Unit = {},
    swipeBack: @Composable () -> Modifier = { Modifier },
    extra: NavGraphBuilder.(NavController) -> Unit = {},
    onNav: (NavController) -> Unit = {},
) {
  val nav = rememberNavController()
  onNav(nav)
  LaunchedEffect(startScan) {
    if (startScan) {
      nav.navigate(Routes.register(scan = true))
      onStarted()
    }
  }
  // 页面切换：新页面从右侧滑入，旧页面向左让出一点并淡出；返回时反过来（与系统手势方向一致）
  val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(320, easing = androidx.compose.animation.core.FastOutSlowInEasing)
  val fade = androidx.compose.animation.core.tween<Float>(220)
  // 横移返回：从左边缘向右拖，页面跟手滑出（与系统预测性返回用同一套动画）
  val swipe = LocalUiSettings.current.swipeBack
  val entry by nav.currentBackStackEntryAsState()
  val canPop = entry != null && nav.previousBackStackEntry != null
  NavHost(
      modifier = Modifier.fillMaxSize().then(if (swipe && canPop) swipeBack() else Modifier),
      navController = nav,
      startDestination = Routes.LIST,
      enterTransition = { slideInHorizontally(spec) { it } + fadeIn(fade) },
      exitTransition = { slideOutHorizontally(spec) { -it / 4 } + fadeOut(fade) },
      popEnterTransition = { slideInHorizontally(spec) { -it / 4 } + fadeIn(fade) },
      popExitTransition = { slideOutHorizontally(spec) { it } + fadeOut(fade) },
  ) {
    composable(Routes.LIST) { HomeScreen(nav, it) }
    composable(
        Routes.REGISTER,
        arguments =
            listOf(
                navArgument("id") { type = NavType.LongType; defaultValue = 0L },
                navArgument("date") { type = NavType.StringType; defaultValue = "" },
                navArgument("scan") { type = NavType.BoolType; defaultValue = false },
                navArgument("upload") { type = NavType.BoolType; defaultValue = false },
            )) {
          RegisterScreen(nav, it, scan = it.bool("scan"), upload = it.bool("upload"))
        }
    composable(
        Routes.SCAN,
        // 相机页：淡入淡出（相机预览不适合整页平移）
        enterTransition = { fadeIn(androidx.compose.animation.core.tween(250)) },
        exitTransition = { fadeOut(androidx.compose.animation.core.tween(200)) },
        popEnterTransition = { fadeIn(androidx.compose.animation.core.tween(250)) },
        popExitTransition = { fadeOut(androidx.compose.animation.core.tween(200)) },
        arguments =
            listOf(
                navArgument("mode") { type = NavType.StringType },
                navArgument("date") { type = NavType.StringType; defaultValue = "" },
                navArgument("tag") { type = NavType.StringType; defaultValue = "" },
            )) {
          ScanScreen(
              nav,
              runCatching { ScanMode.valueOf(it.str("mode").orEmpty()) }.getOrDefault(ScanMode.BARCODE),
              it.str("date").orEmpty(),
              it.str("tag").orEmpty())
        }
    composable(
        Routes.PICK,
        arguments =
            listOf(
                navArgument("lat") { type = NavType.StringType; defaultValue = "" },
                navArgument("lng") { type = NavType.StringType; defaultValue = "" },
            )) {
          MapPickScreen(nav, it.str("lat")?.toDoubleOrNull(), it.str("lng")?.toDoubleOrNull())
        }
    composable(Routes.ROUTE, arguments = listOf(navArgument("date") { type = NavType.StringType })) { RouteScreen(nav, it.str("date").orEmpty()) }
    composable(Routes.DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { DetailScreen(nav, it, it.long("id")) }
    composable(Routes.ME) { MeScreen(nav) }
    composable(Routes.ONBOARDING) { OnboardingScreen(review = true, onFinish = { nav.popBackStack() }, onDecline = {}) }
    composable(Routes.KEY_HELP) { KeyTutorialScreen(onBack = { nav.popBackStack() }) }
    composable(Routes.SETTINGS, arguments = listOf(navArgument("page") { type = NavType.StringType })) {
      val page = runCatching { SettingsPage.valueOf(it.str("page").orEmpty()) }.getOrDefault(SettingsPage.DELIVERY)
      SettingsScreen(nav, page)
    }
    composable(Routes.OUTLETS, arguments = listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })) { OutletHomeScreen(nav, it.str("q").orEmpty()) }
    composable(Routes.OUTLET, arguments = listOf(navArgument("code") { type = NavType.StringType })) { OutletDetailScreen(nav, it.str("code").orEmpty()) }
    composable(Routes.OUTLET_GROUPS, arguments = listOf(navArgument("field") { type = NavType.StringType })) { OutletGroupsScreen(nav, it.str("field").orEmpty()) }
    composable(
        Routes.OUTLET_LIST,
        arguments = listOf(navArgument("field") { type = NavType.StringType }, navArgument("value") { type = NavType.StringType })) {
          OutletListScreen(nav, it.str("field").orEmpty(), it.str("value").orEmpty())
        }
    extra(nav)
  }
}

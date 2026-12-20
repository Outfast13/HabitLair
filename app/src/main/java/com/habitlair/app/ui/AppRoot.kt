package com.habitlair.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideIntoContainer
import androidx.compose.animation.slideOutOfContainer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("today", "Today", Icons.Filled.Today),
    Tab("tasks", "Tasks", Icons.Filled.TaskAlt),
    Tab("journal", "Journal", Icons.Filled.Book),
    Tab("timer", "Timer", Icons.Filled.Timer),
    Tab("chat", "AI", Icons.Filled.AutoAwesome)
)

// Material "emphasized" easing: quick start, long soft landing
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
private const val IN_MS = 340
private const val OUT_MS = 200

private fun tabIndex(route: String?): Int = tabs.indexOfFirst { it.route == route?.substringBefore("?") }

private typealias NavScope = AnimatedContentTransitionScope<NavBackStackEntry>

private fun dirFor(from: Int, to: Int) =
    if (from >= 0 && to >= 0 && to < from) AnimatedContentTransitionScope.SlideDirection.Right else AnimatedContentTransitionScope.SlideDirection.Left

/** Shared-axis motion: the new page glides in from the side while the old one fades away. */
private fun NavScope.enterSlide(anim: Boolean): EnterTransition {
    if (!anim) return EnterTransition.None
    val dir = dirFor(tabIndex(initialState.destination.route), tabIndex(targetState.destination.route))
    return slideIntoContainer(dir, tween(IN_MS, easing = EmphasizedDecelerate), initialOffset = { (it * 0.22f).toInt() }) +
        fadeIn(tween(IN_MS - 90, delayMillis = 80, easing = LinearOutSlowInEasing))
}

private fun NavScope.exitSlide(anim: Boolean): ExitTransition {
    if (!anim) return ExitTransition.None
    val dir = dirFor(tabIndex(initialState.destination.route), tabIndex(targetState.destination.route))
    return slideOutOfContainer(dir, tween(OUT_MS, easing = EmphasizedAccelerate), targetOffset = { (it * 0.22f).toInt() }) + fadeOut(tween(110))
}

private fun NavScope.popEnterSlide(anim: Boolean): EnterTransition {
    if (!anim) return EnterTransition.None
    return slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(IN_MS, easing = EmphasizedDecelerate), initialOffset = { (it * 0.22f).toInt() }) +
        fadeIn(tween(IN_MS - 90, delayMillis = 80, easing = LinearOutSlowInEasing))
}

private fun NavScope.popExitSlide(anim: Boolean): ExitTransition {
    if (!anim) return ExitTransition.None
    return slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(OUT_MS, easing = EmphasizedAccelerate), targetOffset = { (it * 0.22f).toInt() }) + fadeOut(tween(110))
}

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore("?")
    val anim = LocalAnim.current
    val density = LocalDensity.current
    val imeOpen by remember { derivedStateOf { WindowInsets.ime.getBottom(density) > 0 } }

    val onTab = route in tabs.map { it.route }
    // Back never leaves the app: from any tab it returns to Today (habits), and on Today it does nothing.
    BackHandler(enabled = onTab) { if (route != "today") nav.goTab("today") }

    Scaffold(
        bottomBar = {
            AnimatedVisibility(
                visible = onTab && !imeOpen,
                enter = slideInVertically(tween(240, easing = EmphasizedDecelerate)) { it } + fadeIn(tween(200)),
                exit = slideOutVertically(tween(180, easing = EmphasizedAccelerate)) { it } + fadeOut(tween(120))
            ) {
                NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route, onClick = { nav.goTab(t.route) },
                            icon = { Icon(t.icon, t.label) }, label = { Text(t.label) }
                        )
                    }
                }
            }
        }
    ) { pv ->
        NavHost(
            nav, startDestination = "today", modifier = Modifier.padding(pv).consumeWindowInsets(pv).imePadding(),
            enterTransition = { enterSlide(anim) }, exitTransition = { exitSlide(anim) },
            popEnterTransition = { popEnterSlide(anim) }, popExitTransition = { popExitSlide(anim) }
        ) {
            composable("today") { TodayScreen(nav) }
            composable("tasks") { TasksScreen(nav) }
            composable("journal") { JournalScreen(nav) }
            composable("timer") { TimerScreen() }
            composable("chat") { AiChatScreen(nav) }
            composable("categories") { CategoriesScreen(nav) }
            composable("habit/{id}", listOf(navArgument("id") { type = NavType.LongType })) { HabitDetailScreen(it.arguments?.getLong("id") ?: 0L, nav) }
            composable("aihistory") { AiHistoryScreen(nav) }
            composable("settings") { SettingsScreen(nav) }
            composable("calendar") { HabitCalendarScreen(nav) }
            composable("donate") { DonationScreen(nav) }
            composable("nobegging") { NoBeggingScreen(nav) }
        }
    }
}

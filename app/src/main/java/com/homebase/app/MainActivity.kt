package com.homebase.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.homebase.app.data.HomeStore
import com.homebase.app.ui.FoodScreen
import com.homebase.app.ui.HomeScreen
import com.homebase.app.ui.HomeTheme
import com.homebase.app.ui.MoneyScreen
import com.homebase.app.ui.SettingsScreen
import com.homebase.app.ui.ShareSheet
import com.homebase.app.ui.TodayScreen

class MainActivity : ComponentActivity() {

    private data class Tab(val id: String, val label: String, val icon: Int)

    private val tabs = listOf(
        Tab("today", "Today", R.drawable.ic_today),
        Tab("money", "Money", R.drawable.ic_money),
        Tab("food", "Food", R.drawable.ic_food),
        Tab("home", "Home", R.drawable.ic_house),
    )

    private var tab by mutableStateOf("today")
    private var settingsOpen by mutableStateOf(false)
    private var shared by mutableStateOf<SharedText?>(null)

    data class SharedText(val subject: String, val text: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        HomeStore.init(this)
        handle(intent)
        askForNotifications()
        setContent {
            HomeTheme {
                val data by HomeStore.data.collectAsStateWithLifecycle()
                BackHandler(enabled = settingsOpen || tab != "today") {
                    if (settingsOpen) settingsOpen = false else tab = "today"
                }
                if (settingsOpen) {
                    SettingsScreen(data, onClose = { settingsOpen = false })
                } else {
                    val pager = rememberPagerState(initialPage = tabs.indexOfFirst { it.id == tab }.coerceAtLeast(0)) { tabs.size }
                    LaunchedEffect(tab) { pager.animateScrollToPage(tabs.indexOfFirst { it.id == tab }.coerceAtLeast(0)) }
                    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { tab = tabs[it].id } }
                    Scaffold(bottomBar = { BottomBar(pager) }) { pad ->
                        HorizontalPager(pager, Modifier.fillMaxSize().padding(pad)) { page ->
                            Box(Modifier.fillMaxSize()) {
                                when (tabs[page].id) {
                                    "money" -> MoneyScreen(data)
                                    "food" -> FoodScreen(data)
                                    "home" -> HomeScreen(data)
                                    else -> TodayScreen(data, openSettings = { settingsOpen = true }, openTab = { tab = it })
                                }
                            }
                        }
                    }
                }
                shared?.let { s -> ShareSheet(s.subject, s.text, onDone = { shared = null; tab = it ?: tab }) }
            }
        }
    }

    @Composable
    private fun BottomBar(pager: PagerState) {
        NavigationBar {
            tabs.forEachIndexed { i, t ->
                NavigationBarItem(
                    selected = pager.targetPage == i,
                    onClick = { tab = t.id },
                    icon = { Icon(painterResource(t.icon), contentDescription = null) },
                    label = { Text(t.label) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        when (val target = intent.getStringExtra(EXTRA_TAB)) {
            null -> {}
            SETTINGS -> settingsOpen = true
            else -> { tab = target; settingsOpen = false }
        }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            if (text.isNotBlank()) shared = SharedText(intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty(), text)
        }
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        HomeStore.rollForward()
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val SETTINGS = "settings"
    }
}

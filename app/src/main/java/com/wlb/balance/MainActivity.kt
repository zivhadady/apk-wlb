package com.wlb.balance

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.wlb.balance.data.isHebrew
import com.wlb.balance.data.tr
import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wlb.balance.data.Repository
import com.wlb.balance.notify.Notifier
import com.wlb.balance.ui.InsightsScreen
import com.wlb.balance.ui.SettingsScreen
import com.wlb.balance.ui.SummaryScreen
import com.wlb.balance.ui.TodayScreen
import com.wlb.balance.ui.WlbTheme

class MainActivity : ComponentActivity() {

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        Notifier.sync(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifier.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)

        val repo = Repository.get(this)
        setContent {
            // Direction follows the app's language, so English never shows mirrored and vice versa.
            val direction = if (isHebrew) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides direction) { WlbTheme {
                val data by repo.data.collectAsStateWithLifecycle()
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val tabs = listOf(
                    tr("Hours", "שעות") to Icons.Outlined.TableChart,
                    tr("Insights", "תובנות") to Icons.Outlined.Insights,
                    tr("Summary", "סיכום") to Icons.Outlined.Summarize,
                    tr("Settings", "הגדרות") to Icons.Outlined.Settings,
                )
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            tabs.forEachIndexed { i, (label, icon) ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = { tab = i },
                                    icon = { Icon(icon, contentDescription = null) },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                ) { padding ->
                    val mod = Modifier.padding(padding)
                    val changed = { Notifier.sync(this) }
                    when (tab) {
                        0 -> TodayScreen(data, repo, changed, mod)
                        1 -> InsightsScreen(data, repo, changed, mod)
                        2 -> SummaryScreen(data, repo, changed, mod)
                        else -> SettingsScreen(data, repo, changed, mod)
                    }
                }
            } }
        }
    }

    override fun onResume() {
        super.onResume()
        Notifier.sync(this)
    }
}

package com.luobi.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.navigation.LuoBiDestination
import com.luobi.app.ui.placeholders.StagePlaceholderScreen
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.LuoBiTheme
import com.luobi.app.ui.today.TodayScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LuoBiTheme {
                LuoBiAppShell()
            }
        }
    }
}

@Composable
fun LuoBiAppShell(
    initialDestination: LuoBiDestination = LuoBiDestination.TODAY,
) {
    var currentDestination by remember { mutableStateOf(initialDestination) }
    val reduceMotion = rememberReduceMotion()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .statusBarsPadding(),
        containerColor = LuoBiColors.PaperBackground,
        bottomBar = {
            LuoBiBottomBar(
                current = currentDestination,
                onSelect = { currentDestination = it },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Crossfade(
                targetState = currentDestination,
                animationSpec = LuoBiMotion.pageSpec(reduceMotion = reduceMotion),
                label = "tab_crossfade",
            ) { destination ->
                when (destination) {
                    LuoBiDestination.TODAY -> TodayScreen(
                        onNavigateToCalendar = { currentDestination = LuoBiDestination.CALENDAR },
                    )
                    LuoBiDestination.CALENDAR -> StagePlaceholderScreen(
                        title = "日历",
                        subtitle = "月/周手势切换、待办顺延\n计时轴与每日一分钟复盘",
                        stageHint = "阶段 3 上线",
                    )
                    LuoBiDestination.ANALYTICS -> StagePlaceholderScreen(
                        title = "分析",
                        subtitle = "分科时长图表、学习趋势折线\n打卡热力图与周复盘信笺",
                        stageHint = "阶段 2 / 4 上线",
                    )
                    LuoBiDestination.RESOURCES -> StagePlaceholderScreen(
                        title = "资料",
                        subtitle = "多级分类文件夹、PDF / Word 阅览\n网址收藏卡片与本地私密锁",
                        stageHint = "阶段 4 上线",
                    )
                }
            }
        }
    }
}

@Composable
private fun LuoBiBottomBar(
    current: LuoBiDestination,
    onSelect: (LuoBiDestination) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LuoBiColors.CardIvory)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = LuoBiColors.DividerStroke)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LuoBiDestination.entries.forEach { destination ->
                val selected = destination == current
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .luobiPressFeedback { onSelect(destination) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = if (selected) destination.selectedIcon else destination.icon,
                        contentDescription = destination.label,
                        tint = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = destination.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Preview(
    name = "落笔_主壳子_今日",
    showBackground = true,
    backgroundColor = 0xFFF7F3EB,
    widthDp = 412,
    heightDp = 915,
)
@Composable
fun LuoBiAppShellTodayPreview() {
    LuoBiTheme {
        LuoBiAppShell(initialDestination = LuoBiDestination.TODAY)
    }
}

@Preview(
    name = "落笔_主壳子_分析占位",
    showBackground = true,
    backgroundColor = 0xFFF7F3EB,
    widthDp = 412,
    heightDp = 915,
)
@Composable
fun LuoBiAppShellAnalyticsPreview() {
    LuoBiTheme {
        LuoBiAppShell(initialDestination = LuoBiDestination.ANALYTICS)
    }
}

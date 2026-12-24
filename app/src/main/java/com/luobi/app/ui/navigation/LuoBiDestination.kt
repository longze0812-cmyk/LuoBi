package com.luobi.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.ui.graphics.vector.ImageVector

enum class LuoBiDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    TODAY("today", "今日", Icons.Outlined.EditNote, Icons.Rounded.EditNote),
    CALENDAR("calendar", "日历", Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
    ANALYTICS("analytics", "分析", Icons.Outlined.BarChart, Icons.Rounded.BarChart),
    RESOURCES("resources", "资料", Icons.Outlined.FolderOpen, Icons.Rounded.FolderOpen),
}

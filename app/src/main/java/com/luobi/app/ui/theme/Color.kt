package com.luobi.app.ui.theme

import androidx.compose.ui.graphics.Color

// 暖纸书房风核心色板
object LuoBiColors {
    val PaperBackground = Color(0xFFF7F3EB) // 主背景（暖宣纸/米白）
    val CardIvory = Color(0xFFFFFDF9)       // 卡片底色（象牙白）
    val SecondaryFill = Color(0xFFEFE9DE)   // 次级底色/输入框
    val DividerStroke = Color(0xFFE3DACB)   // 细分隔线/描边

    val InkPrimary = Color(0xFF28231D)      // 主文字（松烟墨）
    val InkSecondary = Color(0xFF786D61)    // 次级文字（暖褐灰）
    val InkMuted = Color(0xFFA09588)        // 弱化文字/占位符

    val AccentPine = Color(0xFF2F5243)      // 主强调色（黛青/深墨绿）
    val AccentPineSoft = Color(0xFFE4ECE8)  // 黛青极浅底
    val AccentPineMuted = Color(0xFF567467) // 黛青柔化色

    val StampVermilion = Color(0xFFB8523A)     // 印章点缀色（朱砂/陶土红）
    val StampVermilionSoft = Color(0xFFF6E7E2) // 朱砂极浅底
}

// 10 个低饱和度、协调温润的手账科目专属色
data class SubjectColorOption(
    val id: String,
    val name: String,
    val color: Color,
    val softBackground: Color,
)

val LuoBiSubjectPalette = listOf(
    SubjectColorOption("indigo", "靛蓝", Color(0xFF3E5673), Color(0xFFE6ECF2)),
    SubjectColorOption("amber", "琥珀", Color(0xFFA87336), Color(0xFFF6ECE0)),
    SubjectColorOption("bean", "豆沙", Color(0xFF9C5D5B), Color(0xFFF4E8E7)),
    SubjectColorOption("gamboge", "藤黄", Color(0xFFB28B34), Color(0xFFF7F0DE)),
    SubjectColorOption("bamboo", "竹青", Color(0xFF4F785B), Color(0xFFE7F0E9)),
    SubjectColorOption("ochre", "赭石", Color(0xFF8C5A3C), Color(0xFFF2E9E2)),
    SubjectColorOption("lilac", "灰紫", Color(0xFF72627C), Color(0xFFECE8EF)),
    SubjectColorOption("ink", "黛黑", Color(0xFF3E3B37), Color(0xFFE8E6E3)),
    SubjectColorOption("slate", "青灰", Color(0xFF547075), Color(0xFFE7EEF0)),
    SubjectColorOption("lotus", "藕荷", Color(0xFF9E7583), Color(0xFFF3EBEE)),
)

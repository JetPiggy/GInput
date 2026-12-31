package com.jetpiggy.ginput.keyboard

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.settings.CustomKeycapColor
import com.jetpiggy.ginput.settings.CustomKeycapOpacity
import com.jetpiggy.ginput.settings.KeyboardSettings
import com.jetpiggy.ginput.settings.KeyboardTheme
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 特殊品牌與自訂底圖主題的繪製風格；Standard 是一般的純色或漸變主題。 */
enum class KeyboardThemeStyle {
    Standard,
    JetPiggySticker,
    JetPiggyCloudSea,
    CustomPhoto,
}

@Immutable
data class KeyboardColors(
    /** 鍵盤和候選列的底色。 */
    val background: Color,
    /** 字母鍵、數字鍵、空白鍵和「，」「。」。 */
    val key: Color,
    /** Shift、Delete、Emoji、123、Enter；也用作首選字的底色。 */
    val functionKey: Color,
    /** 按下時的底色：所有按鍵、候選字和工具列。 */
    val pressedKey: Color,
    /** 主標示、按鍵圖示和候選字。 */
    val label: Color,
    /** 角落小字、工具列和候選列最右的按鈕。 */
    val secondaryLabel: Color,
    /** 記憶字的綠色。 */
    val remembered: Color,
    /** 記憶字的淺綠底（深色主題是深綠底），候選列和候選字格都用。 */
    val rememberedChip: Color,
    /** 「空白鍵選中文」模式下，首選字剛好是記憶字時的底色；和首選字的灰底一樣比一般的底色突出一級。 */
    val rememberedChipMarked: Color,
    /** 按鍵底部實色陰影。 */
    val keyShadow: Color,
    /** 候選列的分隔線。 */
    val divider: Color,
    /** 大寫鎖定時 Shift 鍵的底色和圖示。 */
    val accent: Color,
    val onAccent: Color,
    /** 單次大寫時 Shift 鍵的底色和圖示。 */
    val accentSoft: Color,
    val onAccentSoft: Color,
    /** 按鍵放大預覽的底色；深色時比按鍵亮一級。 */
    val preview: Color,
    /** 漸變主題的底色，鋪滿整個鍵盤；這時 background 是漸變最上面的顏色。純色主題是 null。 */
    val gradient: KeyboardGradient? = null,
    /** 品牌與自訂主題的專屬繪製風格。 */
    val style: KeyboardThemeStyle = KeyboardThemeStyle.Standard,
    /** 按鍵鍵面外框色；null 表示不畫外框。 */
    val keyBorder: Color? = null,
    /** 按鍵鍵面外框闊度。 */
    val keyBorderWidth: Dp = 0.dp,
    /** 按鍵底部陰影厚度（一般主題 1dp，飛豬貼紙 2dp 立體感）。 */
    val keyShadowDepth: Dp = 1.dp,
    /** 空白鍵專屬底色（例如飛豬貼紙粉紅、雲海透明窗）；null 時跟隨 key。 */
    val spaceKeyColor: Color? = null,
    /** Enter 鍵專屬底色（例如飛豬貼紙披風紅、雲海青綠）；null 時跟隨 functionKey。 */
    val enterKeyColor: Color? = null,
    /** Enter 鍵專屬圖示色；null 時跟隨 label。 */
    val onEnterKey: Color? = null,
    /** Emoji 鍵專屬底色（例如飛豬貼紙淺粉）；null 時跟隨 functionKey。 */
    val emojiKeyColor: Color? = null,
    /** 候選列專屬柔光半透明底層，讓底圖主題的候選字保持高對比；null 表示透明透出鍵盤底色。 */
    val barBackground: Color? = null,
    /** 全鍵盤插畫底圖資源（例如飛豬雲海日夜底圖）；null 表示不用圖片資源。 */
    @DrawableRes val backgroundRes: Int? = null,
    /** 重複平鋪底板暗紋資源（例如飛豬貼紙畫紙塗鴉）；null 表示不用暗紋。 */
    @DrawableRes val patternRes: Int? = null,
    /** 使用者自選的相片底圖（只限 CustomPhoto 主題）。 */
    val customBackground: ImageBitmap? = null,
    /** 使用者相片底部 15% 的平均相對亮度，用來決定底部導航列圖示深淺。 */
    val customBottomLuminance: Float? = null,
) {
    /**
     * 鍵盤底部導航列的圖示（收起鍵盤、切換輸入法等）用深色：鍵盤最底的底色夠淺，深色圖示比白色的對比高。
     * 自訂相片主題按相片底部亮度判斷；漸變主題看最後一個色位。
     */
    val darkNavigationIcons: Boolean
        get() = when {
            customBackground != null && customBottomLuminance != null -> customBottomLuminance > DARK_ICON_LUMINANCE
            else -> (gradient?.colors?.last() ?: background).luminance() > DARK_ICON_LUMINANCE
        }
}

/** WCAG 的相對亮度高過這個值，黑色比白色的對比高。 */
private const val DARK_ICON_LUMINANCE = 0.179f

/**
 * 漸變的底色：色位平均分佈，角度跟 CSS 的 linear-gradient（180 是由上到下，135 是由左上到右下）。
 * 半透明的按鍵疊在上面，讓漸變透出來。
 */
@Immutable
data class KeyboardGradient(val angle: Float, val colors: List<Color>) {

    /** 鋪滿 size 時漸變線的起點和終點：和 CSS 一樣穿過中心，兩端剛好碰到最遠的兩個角。 */
    fun line(size: Size): Pair<Offset, Offset> {
        val radians = Math.toRadians(angle.toDouble())
        val direction = Offset(sin(radians).toFloat(), -cos(radians).toFloat())
        val half = (abs(size.width * direction.x) + abs(size.height * direction.y)) / 2
        return size.center - direction * half to size.center + direction * half
    }
}

/** 一套主題的淺色和深色兩組顏色。 */
private class ThemePalette(val light: KeyboardColors, val dark: KeyboardColors)

// 各主題的顏色按 Claude Design 的「GInput 鍵盤設計稿」（GInput Keyboard Themes 頁，2026-10-11）。
// 「預設」是原來的冷灰；只有淺色的記憶字比設計稿的 #2E7D32 深，首選字有底色時也看得清楚。
// 記憶字的底色（rememberedChip、rememberedChipMarked）不在設計稿裏：用各主題記憶字的色相計算，
// 綠字對它至少 4.5:1，和候選列的底色也有明顯分別。
// 2026-11 加的 20 套按設計稿「GInput 新主題 20 套」的 themes.json；記憶字的底色同樣按色相計算。
// 漸變主題的 background 是漸變最上面的顏色；半透明的顏色疊在底色上，對比按每個色位計算。
// 改了顏色要跑 KeyboardColorsTest，確認對比仍然合格。

private val DefaultPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFE6E8EC),
        key = Color(0xFFFFFFFF),
        functionKey = Color(0xFFC8CDD4),
        pressedKey = Color(0xFFB4BAC3),
        label = Color(0xFF1B1B1F),
        secondaryLabel = Color(0xFF5E636B),
        remembered = Color(0xFF1B5E20),
        rememberedChip = Color(0xFFCFECCB),
        rememberedChipMarked = Color(0xFFB6D5B2),
        keyShadow = Color(0xFFABB1BA),
        divider = Color(0xFFBCC1C9),
        accent = Color(0xFF2F62D1),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFD4E0FA),
        onAccentSoft = Color(0xFF1D4CB3),
        preview = Color(0xFFFFFFFF),
    ),
    dark = KeyboardColors(
        background = Color(0xFF17181B),
        key = Color(0xFF3A3B40),
        functionKey = Color(0xFF2A2B30),
        pressedKey = Color(0xFF55575D),
        label = Color(0xFFE6E6EA),
        secondaryLabel = Color(0xFFA8ACB3),
        remembered = Color(0xFF81C784),
        rememberedChip = Color(0xFF1D371F),
        rememberedChipMarked = Color(0xFF2A4A2C),
        keyShadow = Color(0xFF0C0D0F),
        divider = Color(0xFF3F4147),
        accent = Color(0xFF8FB2FF),
        onAccent = Color(0xFF0D1B3D),
        accentSoft = Color(0xFF2B3A5C),
        onAccentSoft = Color(0xFFB5CBFF),
        preview = Color(0xFF4A4B51),
    ),
)

private val MilkTeaPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFE8DED1),
        key = Color(0xFFFCF8F2),
        functionKey = Color(0xFFD3C2AE),
        pressedKey = Color(0xFFB9A48D),
        label = Color(0xFF2A1F17),
        secondaryLabel = Color(0xFF6B5A4B),
        remembered = Color(0xFF215C28),
        rememberedChip = Color(0xFFC4E4C2),
        rememberedChipMarked = Color(0xFFACCDAB),
        keyShadow = Color(0xFFC2B19C),
        divider = Color(0xFFCDBDA9),
        accent = Color(0xFF7A4626),
        onAccent = Color(0xFFFFF6EA),
        accentSoft = Color(0xFFF2C2A2),
        onAccentSoft = Color(0xFF6B3414),
        preview = Color(0xFFFCF8F2),
    ),
    dark = KeyboardColors(
        background = Color(0xFF1B1511),
        key = Color(0xFF3D3229),
        functionKey = Color(0xFF29211B),
        pressedKey = Color(0xFF5A4A3E),
        label = Color(0xFFF1E7DB),
        secondaryLabel = Color(0xFFB9A999),
        remembered = Color(0xFF8FCB8A),
        rememberedChip = Color(0xFF1E361D),
        rememberedChipMarked = Color(0xFF2B492A),
        keyShadow = Color(0xFF0B0806),
        divider = Color(0xFF45392F),
        accent = Color(0xFFEBD5B5),
        onAccent = Color(0xFF3A2414),
        accentSoft = Color(0xFF5A3A2A),
        onAccentSoft = Color(0xFFF2C4A2),
        preview = Color(0xFF4D4035),
    ),
)

private val TramPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFE6E2CF),
        key = Color(0xFFFCFAF1),
        functionKey = Color(0xFFCCC6AC),
        pressedKey = Color(0xFFB1AA8D),
        label = Color(0xFF16221B),
        secondaryLabel = Color(0xFF5A6157),
        remembered = Color(0xFF3D5903),
        rememberedChip = Color(0xFFD5E4B0),
        rememberedChipMarked = Color(0xFFBCCD93),
        keyShadow = Color(0xFFBAB49A),
        divider = Color(0xFFC6C0A6),
        accent = Color(0xFF1D5A3B),
        onAccent = Color(0xFFFBF6E3),
        accentSoft = Color(0xFFC8E3CE),
        onAccentSoft = Color(0xFF16492D),
        preview = Color(0xFFFCFAF1),
    ),
    dark = KeyboardColors(
        background = Color(0xFF0F1713),
        key = Color(0xFF27342D),
        functionKey = Color(0xFF18211C),
        pressedKey = Color(0xFF405048),
        label = Color(0xFFEEEAD9),
        secondaryLabel = Color(0xFFAAB4A9),
        remembered = Color(0xFFB0D45F),
        rememberedChip = Color(0xFF2B3416),
        rememberedChipMarked = Color(0xFF3B4621),
        keyShadow = Color(0xFF050806),
        divider = Color(0xFF2F3C35),
        accent = Color(0xFF86CFA2),
        onAccent = Color(0xFF0E2A1B),
        accentSoft = Color(0xFF1F4231),
        onAccentSoft = Color(0xFFA9DFBB),
        preview = Color(0xFF35443C),
    ),
)

private val HarbourPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFD5E2F0),
        key = Color(0xFFF6FAFF),
        functionKey = Color(0xFFAFC4DB),
        pressedKey = Color(0xFF93A9C2),
        label = Color(0xFF0F1B2A),
        secondaryLabel = Color(0xFF4A5A6C),
        remembered = Color(0xFF105A2C),
        rememberedChip = Color(0xFFC2E5C8),
        rememberedChipMarked = Color(0xFFA5CBAC),
        keyShadow = Color(0xFFA0B4CA),
        divider = Color(0xFFAABED4),
        accent = Color(0xFFA2690E),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFF5DDB0),
        onAccentSoft = Color(0xFF6A4100),
        preview = Color(0xFFF6FAFF),
    ),
    dark = KeyboardColors(
        background = Color(0xFF0B1220),
        key = Color(0xFF22304A),
        functionKey = Color(0xFF131D30),
        pressedKey = Color(0xFF36476A),
        label = Color(0xFFE3EAF5),
        secondaryLabel = Color(0xFFA2B0C6),
        remembered = Color(0xFF82C98E),
        rememberedChip = Color(0xFF1A3620),
        rememberedChipMarked = Color(0xFF264A2D),
        keyShadow = Color(0xFF03060C),
        divider = Color(0xFF26334A),
        accent = Color(0xFFF2B85B),
        onAccent = Color(0xFF231600),
        accentSoft = Color(0xFF41371F),
        onAccentSoft = Color(0xFFF3CF8A),
        preview = Color(0xFF2E3D5A),
    ),
)

private val SakuraPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFEFE2E4),
        key = Color(0xFFFFF9FA),
        functionKey = Color(0xFFD5C6C8),
        pressedKey = Color(0xFFBDABAE),
        label = Color(0xFF2B1A1F),
        secondaryLabel = Color(0xFF6E5960),
        remembered = Color(0xFF1E6131),
        rememberedChip = Color(0xFFC7EACB),
        rememberedChipMarked = Color(0xFFAED3B2),
        keyShadow = Color(0xFFCDB8BC),
        divider = Color(0xFFD7C3C7),
        accent = Color(0xFFB0456A),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFF9C2D4),
        onAccentSoft = Color(0xFF7A2445),
        preview = Color(0xFFFFF9FA),
    ),
    dark = KeyboardColors(
        background = Color(0xFF1B1416),
        key = Color(0xFF3C2F34),
        functionKey = Color(0xFF2A2125),
        pressedKey = Color(0xFF59474E),
        label = Color(0xFFF4E7EB),
        secondaryLabel = Color(0xFFC0AAB1),
        remembered = Color(0xFF8FCB95),
        rememberedChip = Color(0xFF1B361F),
        rememberedChipMarked = Color(0xFF284A2C),
        keyShadow = Color(0xFF0B0607),
        divider = Color(0xFF45363C),
        accent = Color(0xFFF2A9C0),
        onAccent = Color(0xFF3A0F1F),
        accentSoft = Color(0xFF58303F),
        onAccentSoft = Color(0xFFF6C6D5),
        preview = Color(0xFF4C3C42),
    ),
)

private val NeonPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFE3DCEB),
        key = Color(0xFFFCFAFF),
        functionKey = Color(0xFFCBC0DC),
        pressedKey = Color(0xFFAC9EC3),
        label = Color(0xFF17121F),
        secondaryLabel = Color(0xFF594F69),
        remembered = Color(0xFF0F5B30),
        rememberedChip = Color(0xFFBFE4C7),
        rememberedChipMarked = Color(0xFFA6CEB0),
        keyShadow = Color(0xFFB5A9C7),
        divider = Color(0xFFC0B4D2),
        accent = Color(0xFFC0157A),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFC3ECEF),
        onAccentSoft = Color(0xFF005A63),
        preview = Color(0xFFFCFAFF),
    ),
    dark = KeyboardColors(
        background = Color(0xFF000000),
        key = Color(0xFF26222F),
        functionKey = Color(0xFF110F15),
        pressedKey = Color(0xFF3F394B),
        label = Color(0xFFF2EEF8),
        secondaryLabel = Color(0xFFACA6B9),
        remembered = Color(0xFF7CDE9E),
        rememberedChip = Color(0xFF163722),
        rememberedChipMarked = Color(0xFF214A30),
        keyShadow = Color(0xFF0D0B11),
        divider = Color(0xFF2A2632),
        accent = Color(0xFFFF4FB0),
        onAccent = Color(0xFF2A0019),
        accentSoft = Color(0xFF003B41),
        onAccentSoft = Color(0xFF5CE6EE),
        preview = Color(0xFF322D3D),
    ),
)

private val SunsetPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFFFCB94),
        key = Color(0xB8FFFFFF),
        functionKey = Color(0x5CFFFFFF),
        pressedKey = Color(0xFFE8AEBB),
        label = Color(0xFF2A1630),
        secondaryLabel = Color(0xFF5B3150),
        remembered = Color(0xFF1B5A27),
        rememberedChip = Color(0xFFCBEBD1),
        rememberedChipMarked = Color(0xFFB2D7B9),
        keyShadow = Color(0x476B2C4F),
        divider = Color(0x386B2C4F),
        accent = Color(0xFF8A2D6B),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFFBD6DF),
        onAccentSoft = Color(0xFF7A2352),
        preview = Color(0xFFFFF7F2),
        gradient = KeyboardGradient(angle = 180f, colors = listOf(Color(0xFFFFCB94), Color(0xFFF6A7A6), Color(0xFFCDA6DB))),
    ),
    dark = KeyboardColors(
        background = Color(0xFF1F1336),
        key = Color(0x21FFFFFF),
        functionKey = Color(0x38000000),
        pressedKey = Color(0x42FFFFFF),
        label = Color(0xFFFCEEE6),
        secondaryLabel = Color(0xFFD9B9BA),
        remembered = Color(0xFF8FD69A),
        rememberedChip = Color(0xFF1C3620),
        rememberedChipMarked = Color(0xFF28482D),
        keyShadow = Color(0x73000000),
        divider = Color(0x24FFFFFF),
        accent = Color(0xFFFFA06C),
        onAccent = Color(0xFF2C0F10),
        accentSoft = Color(0xFF55263F),
        onAccentSoft = Color(0xFFFFC5A3),
        preview = Color(0xFF5E3A58),
        gradient = KeyboardGradient(angle = 180f, colors = listOf(Color(0xFF1F1336), Color(0xFF3B1838), Color(0xFF5C2421))),
    ),
)

private val AuroraPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFCBF1E2),
        key = Color(0xB2FFFFFF),
        functionKey = Color(0x57FFFFFF),
        pressedKey = Color(0xFFB9C4E6),
        label = Color(0xFF141F36),
        secondaryLabel = Color(0xFF454F6B),
        remembered = Color(0xFF2F5E12),
        rememberedChip = Color(0xFFD7EBCB),
        rememberedChipMarked = Color(0xFFC0D7B2),
        keyShadow = Color(0x3D2A3566),
        divider = Color(0x332A3566),
        accent = Color(0xFF0E6B66),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFC5EDE3),
        onAccentSoft = Color(0xFF0A4E4A),
        preview = Color(0xFFF8FBFF),
        gradient = KeyboardGradient(angle = 180f, colors = listOf(Color(0xFFCBF1E2), Color(0xFFD3DAF6), Color(0xFFE4D0F2))),
    ),
    dark = KeyboardColors(
        background = Color(0xFF0C3A3B),
        key = Color(0x1CFFFFFF),
        functionKey = Color(0x38000000),
        pressedKey = Color(0x3DFFFFFF),
        label = Color(0xFFE8F4F6),
        secondaryLabel = Color(0xFFA9BCD0),
        remembered = Color(0xFFC3E68B),
        rememberedChip = Color(0xFF2C361C),
        rememberedChipMarked = Color(0xFF3C4828),
        keyShadow = Color(0x73000000),
        divider = Color(0x21FFFFFF),
        accent = Color(0xFF6BE3C6),
        onAccent = Color(0xFF03251F),
        accentSoft = Color(0xFF183F55),
        onAccentSoft = Color(0xFF94EEDA),
        preview = Color(0xFF2B3F63),
        gradient = KeyboardGradient(angle = 180f, colors = listOf(Color(0xFF0C3A3B), Color(0xFF0F2347), Color(0xFF25164B))),
    ),
)

private val SeaSaltPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFCBE6FA),
        key = Color(0xBDFFFFFF),
        functionKey = Color(0x61FFFFFF),
        pressedKey = Color(0xFFABD3E6),
        label = Color(0xFF0E2433),
        secondaryLabel = Color(0xFF3F5868),
        remembered = Color(0xFF1B5E33),
        rememberedChip = Color(0xFFCBEBD7),
        rememberedChipMarked = Color(0xFFB2D7BF),
        keyShadow = Color(0x3D1D4D66),
        divider = Color(0x331D4D66),
        accent = Color(0xFF1468A8),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFC6E4FA),
        onAccentSoft = Color(0xFF0F4E80),
        preview = Color(0xFFFBFEFF),
        gradient = KeyboardGradient(angle = 180f, colors = listOf(Color(0xFFCBE6FA), Color(0xFFD2F5E6))),
    ),
    dark = KeyboardColors(
        background = Color(0xFF0A1E3B),
        key = Color(0x1FFFFFFF),
        functionKey = Color(0x38000000),
        pressedKey = Color(0x40FFFFFF),
        label = Color(0xFFE6F4F8),
        secondaryLabel = Color(0xFFA3C4CF),
        remembered = Color(0xFF93DCA5),
        rememberedChip = Color(0xFF1C3622),
        rememberedChipMarked = Color(0xFF284830),
        keyShadow = Color(0x73000000),
        divider = Color(0x21FFFFFF),
        accent = Color(0xFF72BCFF),
        onAccent = Color(0xFF04203D),
        accentSoft = Color(0xFF163E5E),
        onAccentSoft = Color(0xFFA9D6FF),
        preview = Color(0xFF25485C),
        gradient = KeyboardGradient(angle = 180f, colors = listOf(Color(0xFF0A1E3B), Color(0xFF0A3A40))),
    ),
)

private val HoloPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFF9D1E5),
        key = Color(0xADFFFFFF),
        functionKey = Color(0x57FFFFFF),
        pressedKey = Color(0xFFD2C3EA),
        label = Color(0xFF221D38),
        secondaryLabel = Color(0xFF524A6A),
        remembered = Color(0xFF1C6036),
        rememberedChip = Color(0xFFCBEBD8),
        rememberedChipMarked = Color(0xFFB2D7C0),
        keyShadow = Color(0x3D4A3D7A),
        divider = Color(0x334A3D7A),
        accent = Color(0xFF5A47C8),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFE0D8FB),
        onAccentSoft = Color(0xFF3F2E9E),
        preview = Color(0xFFFFFCFF),
        gradient = KeyboardGradient(angle = 135f, colors = listOf(Color(0xFFF9D1E5), Color(0xFFD4DDFB), Color(0xFFCDF3E5))),
    ),
    dark = KeyboardColors(
        background = Color(0xFF3B2242),
        key = Color(0x1FFFFFFF),
        functionKey = Color(0x38000000),
        pressedKey = Color(0x40FFFFFF),
        label = Color(0xFFF4EEFA),
        secondaryLabel = Color(0xFFC9C1D9),
        remembered = Color(0xFF8EE0A8),
        rememberedChip = Color(0xFF1C3624),
        rememberedChipMarked = Color(0xFF284832),
        keyShadow = Color(0x73000000),
        divider = Color(0x21FFFFFF),
        accent = Color(0xFFC8B4FF),
        onAccent = Color(0xFF231545),
        accentSoft = Color(0xFF3F2F5E),
        onAccentSoft = Color(0xFFE2D6FF),
        preview = Color(0xFF3E3A62),
        gradient = KeyboardGradient(angle = 135f, colors = listOf(Color(0xFF3B2242), Color(0xFF1F2A4B), Color(0xFF173C38))),
    ),
)

private val RedWhiteBluePalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFDCE2EC),
        key = Color(0xFFFFFFFF),
        functionKey = Color(0xFF7499D8),
        pressedKey = Color(0xFF6489CD),
        label = Color(0xFF0A1022),
        secondaryLabel = Color(0xFF3F4A60),
        remembered = Color(0xFF1A5C2A),
        rememberedChip = Color(0xFFCBEBD3),
        rememberedChipMarked = Color(0xFFB2D7BB),
        keyShadow = Color(0xFFA9B6CB),
        divider = Color(0xFFB9C4D6),
        accent = Color(0xFFD3242E),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFC8D7F2),
        onAccentSoft = Color(0xFF1B3E86),
        preview = Color(0xFFFFFFFF),
    ),
    dark = KeyboardColors(
        background = Color(0xFF111317),
        key = Color(0xFF2E323B),
        functionKey = Color(0xFF1F3F8F),
        pressedKey = Color(0xFF4A4F5B),
        label = Color(0xFFF3F5FA),
        secondaryLabel = Color(0xFFAEB5C4),
        remembered = Color(0xFF86D08E),
        rememberedChip = Color(0xFF1C361F),
        rememberedChipMarked = Color(0xFF28482C),
        keyShadow = Color(0xFF050608),
        divider = Color(0xFF2E323A),
        accent = Color(0xFFFF5A61),
        onAccent = Color(0xFF2A0004),
        accentSoft = Color(0xFF4A2328),
        onAccentSoft = Color(0xFFFFC9CC),
        preview = Color(0xFF424754),
    ),
)

private val ChaChaanTengPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFBFE3D2),
        key = Color(0xFFFBF6EA),
        functionKey = Color(0xFFF2C3CB),
        pressedKey = Color(0xFFDDA5B1),
        label = Color(0xFF1E2A25),
        secondaryLabel = Color(0xFF4A5751),
        remembered = Color(0xFF2F5D0E),
        rememberedChip = Color(0xFFD9EBCB),
        rememberedChipMarked = Color(0xFFC1D7B2),
        keyShadow = Color(0xFF9CC7B4),
        divider = Color(0xFFA3CDBA),
        accent = Color(0xFF0F6A61),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFFFD9DE),
        onAccentSoft = Color(0xFF8C2441),
        preview = Color(0xFFFBF6EA),
    ),
    dark = KeyboardColors(
        background = Color(0xFF0E2A26),
        key = Color(0xFF27413C),
        functionKey = Color(0xFF4A2A35),
        pressedKey = Color(0xFF3E5A54),
        label = Color(0xFFF3EEE4),
        secondaryLabel = Color(0xFFB2C6BF),
        remembered = Color(0xFFB4DC7A),
        rememberedChip = Color(0xFF2B361C),
        rememberedChipMarked = Color(0xFF3B4828),
        keyShadow = Color(0xFF061512),
        divider = Color(0xFF244039),
        accent = Color(0xFF7FD8BF),
        onAccent = Color(0xFF06291F),
        accentSoft = Color(0xFF5C3141),
        onAccentSoft = Color(0xFFF7B9C6),
        preview = Color(0xFF36524C),
    ),
)

private val TempleStreetPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFF2E6D0),
        key = Color(0xFFFCF7EC),
        functionKey = Color(0xFFF0C2B0),
        pressedKey = Color(0xFFDDA48E),
        label = Color(0xFF2A1410),
        secondaryLabel = Color(0xFF664238),
        remembered = Color(0xFF225A1E),
        rememberedChip = Color(0xFFCDEBCB),
        rememberedChipMarked = Color(0xFFB4D7B2),
        keyShadow = Color(0xFFD1BC9E),
        divider = Color(0xFFDCC8AA),
        accent = Color(0xFFC9361C),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFF7DA8E),
        onAccentSoft = Color(0xFF6A4300),
        preview = Color(0xFFFCF7EC),
    ),
    dark = KeyboardColors(
        background = Color(0xFF120C0B),
        key = Color(0xFF2D1B18),
        functionKey = Color(0xFF5C1515),
        pressedKey = Color(0xFF4A302B),
        label = Color(0xFFF8ECDC),
        secondaryLabel = Color(0xFFC7AE99),
        remembered = Color(0xFF8FD18A),
        rememberedChip = Color(0xFF1E361C),
        rememberedChipMarked = Color(0xFF2B4828),
        keyShadow = Color(0xFF000000),
        divider = Color(0xFF3A2420),
        accent = Color(0xFFEDBE2F),
        onAccent = Color(0xFF2A1C00),
        accentSoft = Color(0xFF4A3410),
        onAccentSoft = Color(0xFFFFD9A0),
        preview = Color(0xFF3D2722),
    ),
)

private val TaiOPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFBDC9CF),
        key = Color(0xFFF4F1EC),
        functionKey = Color(0xFFE3B497),
        pressedKey = Color(0xFFC99878),
        label = Color(0xFF1B2328),
        secondaryLabel = Color(0xFF454F55),
        remembered = Color(0xFF1E5A2A),
        rememberedChip = Color(0xFFCBEBD2),
        rememberedChipMarked = Color(0xFFB2D7B9),
        keyShadow = Color(0xFF97A6AE),
        divider = Color(0xFF9FAEB6),
        accent = Color(0xFFA7451B),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFF4CDB4),
        onAccentSoft = Color(0xFF7A3110),
        preview = Color(0xFFF4F1EC),
    ),
    dark = KeyboardColors(
        background = Color(0xFF131B20),
        key = Color(0xFF2C3A41),
        functionKey = Color(0xFF4B2D20),
        pressedKey = Color(0xFF45545C),
        label = Color(0xFFECEFF0),
        secondaryLabel = Color(0xFFA9B6BC),
        remembered = Color(0xFF8CCF98),
        rememberedChip = Color(0xFF1C3620),
        rememberedChipMarked = Color(0xFF28482E),
        keyShadow = Color(0xFF05090B),
        divider = Color(0xFF2A363C),
        accent = Color(0xFFEC8A55),
        onAccent = Color(0xFF2A1003),
        accentSoft = Color(0xFF3D5562),
        onAccentSoft = Color(0xFFF7B791),
        preview = Color(0xFF3B4A52),
    ),
)

private val TaroPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFEFE8EE),
        key = Color(0xFFFFFDFA),
        functionKey = Color(0xFFD3BEEA),
        pressedKey = Color(0xFFBBA0DA),
        label = Color(0xFF24182F),
        secondaryLabel = Color(0xFF5C4C6B),
        remembered = Color(0xFF1D5B30),
        rememberedChip = Color(0xFFCBEBD5),
        rememberedChipMarked = Color(0xFFB2D7BD),
        keyShadow = Color(0xFFD4C8D8),
        divider = Color(0xFFD6CCDC),
        accent = Color(0xFF6D47AE),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFE6D7F8),
        onAccentSoft = Color(0xFF4C2B8A),
        preview = Color(0xFFFFFDFA),
    ),
    dark = KeyboardColors(
        background = Color(0xFF211A2C),
        key = Color(0xFF3F3459),
        functionKey = Color(0xFF2C2339),
        pressedKey = Color(0xFF594C75),
        label = Color(0xFFF3ECFA),
        secondaryLabel = Color(0xFFBDB0CF),
        remembered = Color(0xFF8FD3A0),
        rememberedChip = Color(0xFF1C3622),
        rememberedChipMarked = Color(0xFF284830),
        keyShadow = Color(0xFF0D0913),
        divider = Color(0xFF3A3049),
        accent = Color(0xFFC8A7F7),
        onAccent = Color(0xFF25124A),
        accentSoft = Color(0xFF47366A),
        onAccentSoft = Color(0xFFDCC8FF),
        preview = Color(0xFF4E4269),
    ),
)

private val MatchaPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFE1E8C3),
        key = Color(0xFFFFFDF4),
        functionKey = Color(0xFFC5D398),
        pressedKey = Color(0xFFADBE7C),
        label = Color(0xFF1E2410),
        secondaryLabel = Color(0xFF4F583A),
        remembered = Color(0xFF13563A),
        rememberedChip = Color(0xFFCBEBDE),
        rememberedChipMarked = Color(0xFFB2D7C7),
        keyShadow = Color(0xFFB7C394),
        divider = Color(0xFFC1CDA0),
        accent = Color(0xFF58761A),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFE3EEC0),
        onAccentSoft = Color(0xFF3E5609),
        preview = Color(0xFFFFFDF4),
    ),
    dark = KeyboardColors(
        background = Color(0xFF16190F),
        key = Color(0xFF343B21),
        functionKey = Color(0xFF23281A),
        pressedKey = Color(0xFF4B5432),
        label = Color(0xFFF1F2E2),
        secondaryLabel = Color(0xFFB6BC9C),
        remembered = Color(0xFF80D4A2),
        rememberedChip = Color(0xFF1C3626),
        rememberedChipMarked = Color(0xFF284835),
        keyShadow = Color(0xFF070805),
        divider = Color(0xFF30362A),
        accent = Color(0xFFBFD76E),
        onAccent = Color(0xFF1C2606),
        accentSoft = Color(0xFF3B4520),
        onAccentSoft = Color(0xFFD5E89A),
        preview = Color(0xFF434B2C),
    ),
)

private val MangoSagoPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFFCE7BE),
        key = Color(0xFFFFFDF7),
        functionKey = Color(0xFFF7CE74),
        pressedKey = Color(0xFFE8B451),
        label = Color(0xFF2E1D06),
        secondaryLabel = Color(0xFF6A4A1E),
        remembered = Color(0xFF1D5A24),
        rememberedChip = Color(0xFFCBEBCF),
        rememberedChipMarked = Color(0xFFB2D7B6),
        keyShadow = Color(0xFFE6C886),
        divider = Color(0xFFEDCF8E),
        accent = Color(0xFFC9405C),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFFBD3D9),
        onAccentSoft = Color(0xFF8C2038),
        preview = Color(0xFFFFFDF7),
    ),
    dark = KeyboardColors(
        background = Color(0xFF1E160A),
        key = Color(0xFF3E2F17),
        functionKey = Color(0xFF2B200F),
        pressedKey = Color(0xFF58442A),
        label = Color(0xFFFBF0DE),
        secondaryLabel = Color(0xFFC9B38E),
        remembered = Color(0xFF8FD392),
        rememberedChip = Color(0xFF1C361D),
        rememberedChipMarked = Color(0xFF28482A),
        keyShadow = Color(0xFF0A0703),
        divider = Color(0xFF3A2D18),
        accent = Color(0xFFFFA733),
        onAccent = Color(0xFF2E1A00),
        accentSoft = Color(0xFF55283A),
        onAccentSoft = Color(0xFFF8B6C2),
        preview = Color(0xFF4E3C20),
    ),
)

private val BlackSesamePalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFCFCAC5),
        key = Color(0xFFEEEAE6),
        functionKey = Color(0xFFB4ADA7),
        pressedKey = Color(0xFF9C948E),
        label = Color(0xFF1C1917),
        secondaryLabel = Color(0xFF4A4440),
        remembered = Color(0xFF1A5426),
        rememberedChip = Color(0xFFCBEBD2),
        rememberedChipMarked = Color(0xFFB2D7B9),
        keyShadow = Color(0xFFAEA7A1),
        divider = Color(0xFFB5AEA8),
        accent = Color(0xFF37312D),
        onAccent = Color(0xFFF3EEE9),
        accentSoft = Color(0xFFE0D9D2),
        onAccentSoft = Color(0xFF3D3631),
        preview = Color(0xFFF6F3F0),
    ),
    dark = KeyboardColors(
        background = Color(0xFF151312),
        key = Color(0xFF302C2A),
        functionKey = Color(0xFF221F1E),
        pressedKey = Color(0xFF4A4542),
        label = Color(0xFFEDE8E3),
        secondaryLabel = Color(0xFFABA39C),
        remembered = Color(0xFF8DC79A),
        rememberedChip = Color(0xFF1C3622),
        rememberedChipMarked = Color(0xFF28482F),
        keyShadow = Color(0xFF050404),
        divider = Color(0xFF2C2826),
        accent = Color(0xFFD8CFC6),
        onAccent = Color(0xFF1E1A17),
        accentSoft = Color(0xFF3E3834),
        onAccentSoft = Color(0xFFE3DAD1),
        preview = Color(0xFF3E3936),
    ),
)

private val DeepSeaPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFC4DEDF),
        key = Color(0xFFEFF8F7),
        functionKey = Color(0xFF93BEC1),
        pressedKey = Color(0xFF7FAAAE),
        label = Color(0xFF0A2226),
        secondaryLabel = Color(0xFF3B5458),
        remembered = Color(0xFF2D5C12),
        rememberedChip = Color(0xFFD7EBCB),
        rememberedChipMarked = Color(0xFFBFD7B2),
        keyShadow = Color(0xFF9DBFC1),
        divider = Color(0xFFA3C4C6),
        accent = Color(0xFF0D4E5B),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFC2E6EE),
        onAccentSoft = Color(0xFF0B4250),
        preview = Color(0xFFEFF8F7),
    ),
    dark = KeyboardColors(
        background = Color(0xFF031A1F),
        key = Color(0xFF0F3238),
        functionKey = Color(0xFF08252A),
        pressedKey = Color(0xFF1E4A53),
        label = Color(0xFFE2F2F3),
        secondaryLabel = Color(0xFF97B9BE),
        remembered = Color(0xFFB2DE7F),
        rememberedChip = Color(0xFF2A361C),
        rememberedChipMarked = Color(0xFF394828),
        keyShadow = Color(0xFF000608),
        divider = Color(0xFF123137),
        accent = Color(0xFF5FC6E9),
        onAccent = Color(0xFF02202C),
        accentSoft = Color(0xFF0E3E4D),
        onAccentSoft = Color(0xFF9EDFF5),
        preview = Color(0xFF1A434A),
    ),
)

private val MaplePalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFEACDAE),
        key = Color(0xFFFFF7EC),
        functionKey = Color(0xFFD59D6E),
        pressedKey = Color(0xFFC0855A),
        label = Color(0xFF2B160C),
        secondaryLabel = Color(0xFF64402C),
        remembered = Color(0xFF245818),
        rememberedChip = Color(0xFFD1EBCB),
        rememberedChipMarked = Color(0xFFB9D7B2),
        keyShadow = Color(0xFFCFAA84),
        divider = Color(0xFFD7B590),
        accent = Color(0xFF9C2228),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFF5C8BC),
        onAccentSoft = Color(0xFF7E1C1C),
        preview = Color(0xFFFFF7EC),
    ),
    dark = KeyboardColors(
        background = Color(0xFF1C110C),
        key = Color(0xFF3C251A),
        functionKey = Color(0xFF2A1911),
        pressedKey = Color(0xFF573829),
        label = Color(0xFFF7E8DC),
        secondaryLabel = Color(0xFFC4A693),
        remembered = Color(0xFF9AD08A),
        rememberedChip = Color(0xFF22361C),
        rememberedChipMarked = Color(0xFF304828),
        keyShadow = Color(0xFF080402),
        divider = Color(0xFF3A251B),
        accent = Color(0xFFEE5D40),
        onAccent = Color(0xFF2A0600),
        accentSoft = Color(0xFF4E2617),
        onAccentSoft = Color(0xFFF7AC85),
        preview = Color(0xFF4E3225),
    ),
)

private val FirstSnowPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFF1F5F9),
        key = Color(0xFFFFFFFF),
        functionKey = Color(0xFFD8E3EE),
        pressedKey = Color(0xFFC0CFDE),
        label = Color(0xFF13202D),
        secondaryLabel = Color(0xFF4E5D6C),
        remembered = Color(0xFF1B5A30),
        rememberedChip = Color(0xFFCBEBD6),
        rememberedChipMarked = Color(0xFFB2D7BE),
        keyShadow = Color(0xFFC9D6E2),
        divider = Color(0xFFD3DDE7),
        accent = Color(0xFF3F7598),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFD9EAF6),
        onAccentSoft = Color(0xFF24597C),
        preview = Color(0xFFFFFFFF),
    ),
    dark = KeyboardColors(
        background = Color(0xFF1E242C),
        key = Color(0xFF3B4552),
        functionKey = Color(0xFF2A313B),
        pressedKey = Color(0xFF56626F),
        label = Color(0xFFEEF3F8),
        secondaryLabel = Color(0xFFAEBBC8),
        remembered = Color(0xFF8DD3A0),
        rememberedChip = Color(0xFF1C3623),
        rememberedChipMarked = Color(0xFF284831),
        keyShadow = Color(0xFF0E1217),
        divider = Color(0xFF353E49),
        accent = Color(0xFFCFE4F6),
        onAccent = Color(0xFF1A2836),
        accentSoft = Color(0xFF38485A),
        onAccentSoft = Color(0xFFD5E8F8),
        preview = Color(0xFF4A5563),
    ),
)

private val BeachPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFECDCBA),
        key = Color(0xFFFFFBF2),
        functionKey = Color(0xFFD9C597),
        pressedKey = Color(0xFFC6AE7C),
        label = Color(0xFF2A2212),
        secondaryLabel = Color(0xFF5F5134),
        remembered = Color(0xFF245A1F),
        rememberedChip = Color(0xFFCEEBCB),
        rememberedChipMarked = Color(0xFFB5D7B2),
        keyShadow = Color(0xFFD2BF97),
        divider = Color(0xFFD8C59D),
        accent = Color(0xFF08757B),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFF5E1A8),
        onAccentSoft = Color(0xFF6A4A00),
        preview = Color(0xFFFFFBF2),
    ),
    dark = KeyboardColors(
        background = Color(0xFF1A1712),
        key = Color(0xFF3A3426),
        functionKey = Color(0xFF272218),
        pressedKey = Color(0xFF524934),
        label = Color(0xFFF7F0E1),
        secondaryLabel = Color(0xFFC1B59B),
        remembered = Color(0xFF93D59A),
        rememberedChip = Color(0xFF1C361F),
        rememberedChipMarked = Color(0xFF28482C),
        keyShadow = Color(0xFF090805),
        divider = Color(0xFF373022),
        accent = Color(0xFFE6C27A),
        onAccent = Color(0xFF2A1E00),
        accentSoft = Color(0xFF0E3F42),
        onAccentSoft = Color(0xFF6FE0DA),
        preview = Color(0xFF4A4231),
    ),
)

private val HighContrastPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFE0E0E0),
        key = Color(0xFFFFFFFF),
        functionKey = Color(0xFFBDBDBD),
        pressedKey = Color(0xFFA3A3A3),
        label = Color(0xFF000000),
        secondaryLabel = Color(0xFF1F1F1F),
        remembered = Color(0xFF063A0C),
        rememberedChip = Color(0xFFCBEBCF),
        rememberedChipMarked = Color(0xFFB2D7B6),
        keyShadow = Color(0xFF000000),
        divider = Color(0xFF000000),
        accent = Color(0xFF000000),
        onAccent = Color(0xFFFFD400),
        accentSoft = Color(0xFFFFD400),
        onAccentSoft = Color(0xFF000000),
        preview = Color(0xFFFFFFFF),
    ),
    dark = KeyboardColors(
        background = Color(0xFF000000),
        key = Color(0xFF242424),
        functionKey = Color(0xFF383838),
        pressedKey = Color(0xFF525252),
        label = Color(0xFFFFFFFF),
        secondaryLabel = Color(0xFFE6E6E6),
        remembered = Color(0xFF86F592),
        rememberedChip = Color(0xFF1C361F),
        rememberedChipMarked = Color(0xFF28482C),
        keyShadow = Color(0xFF8A8A8A),
        divider = Color(0xFF8A8A8A),
        accent = Color(0xFFFFD400),
        onAccent = Color(0xFF000000),
        accentSoft = Color(0xFF3A3300),
        onAccentSoft = Color(0xFFFFD400),
        preview = Color(0xFF2E2E2E),
    ),
)

private val InkPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFECE5D5),
        key = Color(0xFFFAF6EC),
        functionKey = Color(0xFFD5CFC2),
        pressedKey = Color(0xFFBFB7A8),
        label = Color(0xFF141312),
        secondaryLabel = Color(0xFF4A4641),
        remembered = Color(0xFF1F5524),
        rememberedChip = Color(0xFFCBEBCE),
        rememberedChipMarked = Color(0xFFB2D7B5),
        keyShadow = Color(0xFFC4BCAD),
        divider = Color(0xFFCFC8BA),
        accent = Color(0xFFAD231B),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFF2D3CC),
        onAccentSoft = Color(0xFF7E1912),
        preview = Color(0xFFFAF6EC),
    ),
    dark = KeyboardColors(
        background = Color(0xFF141414),
        key = Color(0xFF2A2927),
        functionKey = Color(0xFF1C1B1A),
        pressedKey = Color(0xFF45433F),
        label = Color(0xFFF3EFE7),
        secondaryLabel = Color(0xFFADA89F),
        remembered = Color(0xFF91CF95),
        rememberedChip = Color(0xFF1C361D),
        rememberedChipMarked = Color(0xFF28482A),
        keyShadow = Color(0xFF030303),
        divider = Color(0xFF2D2C2A),
        accent = Color(0xFFE8604F),
        onAccent = Color(0xFF1E0402),
        accentSoft = Color(0xFF432019),
        onAccentSoft = Color(0xFFF6A799),
        preview = Color(0xFF383634),
    ),
)

private val RetroPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFDAD0B8),
        key = Color(0xFFEFE8D7),
        functionKey = Color(0xFFA29C90),
        pressedKey = Color(0xFF8E8778),
        label = Color(0xFF1C1B17),
        secondaryLabel = Color(0xFF4E4A40),
        remembered = Color(0xFF1E5A22),
        rememberedChip = Color(0xFFCBEBCD),
        rememberedChipMarked = Color(0xFFB2D7B4),
        keyShadow = Color(0xFFB3A88F),
        divider = Color(0xFFBDB39B),
        accent = Color(0xFF35332F),
        onAccent = Color(0xFFF2EAD4),
        accentSoft = Color(0xFFC9C2AF),
        onAccentSoft = Color(0xFF2D2B27),
        preview = Color(0xFFF5F0E2),
    ),
    dark = KeyboardColors(
        background = Color(0xFF080D08),
        key = Color(0xFF102014),
        functionKey = Color(0xFF0A160D),
        pressedKey = Color(0xFF1E3C24),
        label = Color(0xFF7CFF8A),
        secondaryLabel = Color(0xFF45C860),
        remembered = Color(0xFFD2FFC2),
        rememberedChip = Color(0xFF23361C),
        rememberedChipMarked = Color(0xFF314828),
        keyShadow = Color(0xFF000000),
        divider = Color(0xFF173320),
        accent = Color(0xFF7CFF8A),
        onAccent = Color(0xFF031A08),
        accentSoft = Color(0xFF10361A),
        onAccentSoft = Color(0xFF9CFFA7),
        preview = Color(0xFF173322),
    ),
)

private val MorandiPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFDAD5CF),
        key = Color(0xFFF3F0EB),
        functionKey = Color(0xFFBAC4BE),
        pressedKey = Color(0xFFA3AEA7),
        label = Color(0xFF232523),
        secondaryLabel = Color(0xFF545854),
        remembered = Color(0xFF285A30),
        rememberedChip = Color(0xFFCBEBD0),
        rememberedChipMarked = Color(0xFFB2D7B8),
        keyShadow = Color(0xFFBAB4AD),
        divider = Color(0xFFC3BDB6),
        accent = Color(0xFF56707F),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFE8CFCF),
        onAccentSoft = Color(0xFF704649),
        preview = Color(0xFFF3F0EB),
    ),
    dark = KeyboardColors(
        background = Color(0xFF1E1F1E),
        key = Color(0xFF3A3D3B),
        functionKey = Color(0xFF2B2E2C),
        pressedKey = Color(0xFF525654),
        label = Color(0xFFECEBE8),
        secondaryLabel = Color(0xFFAFB2AE),
        remembered = Color(0xFF9CC8A0),
        rememberedChip = Color(0xFF1C361E),
        rememberedChipMarked = Color(0xFF28482B),
        keyShadow = Color(0xFF0B0C0B),
        divider = Color(0xFF343634),
        accent = Color(0xFFA9BCC9),
        onAccent = Color(0xFF1A2630),
        accentSoft = Color(0xFF4B3B3D),
        onAccentSoft = Color(0xFFE8C6C6),
        preview = Color(0xFF474A48),
    ),
)
private val JetPiggyStickerPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFFF7F3E8),
        key = Color(0xFFFFFFFF),
        functionKey = Color(0xFFEAE2D3),
        pressedKey = Color(0xFFFFF0CE),
        label = Color(0xFF161616),
        secondaryLabel = Color(0xFF575046),
        remembered = Color(0xFF165420),
        rememberedChip = Color(0xFFCFECCB),
        rememberedChipMarked = Color(0xFFB5DBB1),
        keyShadow = Color(0xFF161616),
        divider = Color(0xFF161616),
        accent = Color(0xFF266DD3),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFCBE6FF),
        onAccentSoft = Color(0xFF161616),
        preview = Color(0xFFFFFFFF),
        style = KeyboardThemeStyle.JetPiggySticker,
        keyBorder = Color(0xFF161616),
        keyBorderWidth = 1.5.dp,
        keyShadowDepth = 2.dp,
        spaceKeyColor = Color(0xFFF3A6A4),
        enterKeyColor = Color(0xFFE3312D),
        onEnterKey = Color(0xFFFFFFFF),
        emojiKeyColor = Color(0xFFFCE4E3),
        barBackground = Color(0xE0F7F3E8),
        patternRes = R.drawable.brand_kb_doodle_tile,
    ),
    dark = KeyboardColors(
        background = Color(0xFF181A1F),
        key = Color(0xFF2B2E36),
        functionKey = Color(0xFF21242B),
        pressedKey = Color(0xFF3E434F),
        label = Color(0xFFF4F6FA),
        secondaryLabel = Color(0xFFB4BCC8),
        remembered = Color(0xFF8FD994),
        rememberedChip = Color(0xFF1C3620),
        rememberedChipMarked = Color(0xFF284A2D),
        keyShadow = Color(0xFF060709),
        divider = Color(0xFF2C3038),
        accent = Color(0xFF3B82E6),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xFF244A7A),
        onAccentSoft = Color(0xFFD8EEFF),
        preview = Color(0xFF3E434F),
        style = KeyboardThemeStyle.JetPiggySticker,
        keyBorder = Color(0xFF0A0B0E),
        keyBorderWidth = 1.5.dp,
        keyShadowDepth = 2.dp,
        spaceKeyColor = Color(0xFFE69694),
        enterKeyColor = Color(0xFFD9302C),
        onEnterKey = Color(0xFFFFFFFF),
        emojiKeyColor = Color(0xFFF7D5D4),
    ),
)

private val JetPiggyCloudSeaPalette = ThemePalette(
    light = KeyboardColors(
        background = Color(0xFF9BE6DE),
        key = Color(0xD6FFFFFF),
        functionKey = Color(0xCCE0F0F8),
        pressedKey = Color(0xE6BFE3EE),
        label = Color(0xFF14202B),
        secondaryLabel = Color(0xFF354959),
        remembered = Color(0xFF145926),
        rememberedChip = Color(0xD9CDF2DA),
        rememberedChipMarked = Color(0xE6B1DFC2),
        keyShadow = Color(0x3D19374E),
        divider = Color(0x80FFFFFF),
        accent = Color(0xFF1F66B8),
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xE0CBE6FF),
        onAccentSoft = Color(0xFF143A6B),
        preview = Color(0xFFF8FCFF),
        gradient = KeyboardGradient(180f, listOf(Color(0xFF9BE6DE), Color(0xFFC5E5FC), Color(0xFFF6F1E4))),
        style = KeyboardThemeStyle.JetPiggyCloudSea,
        keyBorder = Color(0xEBFFFFFF),
        keyBorderWidth = 1.dp,
        spaceKeyColor = Color(0x9EFFFFFF),
        enterKeyColor = Color(0xEB2EB8A6),
        onEnterKey = Color(0xFFFFFFFF),
        barBackground = Color(0x94FFFFFF),
        backgroundRes = R.drawable.brand_kb_day_cloudsea,
    ),
    dark = KeyboardColors(
        background = Color(0xFF141D2B),
        key = Color(0xBD202B3E),
        functionKey = Color(0xC7172030),
        pressedKey = Color(0xD9334663),
        label = Color(0xFFF2F6FC),
        secondaryLabel = Color(0xFFBAC8DC),
        remembered = Color(0xFF95E2A4),
        rememberedChip = Color(0xD91E442C),
        rememberedChipMarked = Color(0xE62B5C3D),
        keyShadow = Color(0x73000000),
        divider = Color(0x2EFFFFFF),
        accent = Color(0xFF5DA6E8),
        onAccent = Color(0xFF0A1424),
        accentSoft = Color(0xD92B4568),
        onAccentSoft = Color(0xFFD8ECFF),
        preview = Color(0xFF2D3C54),
        gradient = KeyboardGradient(180f, listOf(Color(0xFF141D2B), Color(0xFF1C293D), Color(0xFF233247))),
        style = KeyboardThemeStyle.JetPiggyCloudSea,
        keyBorder = Color(0x26FFFFFF),
        keyBorderWidth = 1.dp,
        spaceKeyColor = Color(0x52202B3E),
        enterKeyColor = Color(0xDB5DA6E8),
        onEnterKey = Color(0xFF0A1424),
        barBackground = Color(0x8A0F1622),
        backgroundRes = R.drawable.brand_kb_night_starflight,
    ),
)

private val CustomPhotoFallbackLight = KeyboardGradient(180f, listOf(Color(0xFFD9F3EE), Color(0xFFF7F3E8)))
private val CustomPhotoFallbackDark = KeyboardGradient(180f, listOf(Color(0xFF1B2733), Color(0xFF12171F)))

/** 自訂相片主題的 8 款鍵帽配色，確保每款色調配高對比文字。 */
internal fun CustomKeycapColor.swatchColor(dark: Boolean): Color = when (this) {
    CustomKeycapColor.Auto -> if (dark) Color(0xFF2C313C) else Color(0xFFFFFFFF)
    CustomKeycapColor.White -> Color(0xFFFFFFFF)
    CustomKeycapColor.Charcoal -> Color(0xFF232730)
    CustomKeycapColor.PiggyPink -> Color(0xFFFFDCE0)
    CustomKeycapColor.SkyBlue -> Color(0xFFD6ECFF)
    CustomKeycapColor.MintTeal -> Color(0xFFD2F3EC)
    CustomKeycapColor.MilkTea -> Color(0xFFF7E9D7)
    CustomKeycapColor.Lavender -> Color(0xFFE9DDFB)
}

/** 組合自訂相片主題的顏色：按鍵帽顏色與不透明度調校，並套用使用者所選的相片底圖。 */
internal fun customPhotoColors(
    dark: Boolean,
    keycapColor: CustomKeycapColor = CustomKeycapColor.Auto,
    opacityPercent: Int = CustomKeycapOpacity.DEFAULT,
    photo: CustomBackgroundState = CustomBackgroundState(),
): KeyboardColors {
    val resolved = if (keycapColor == CustomKeycapColor.Auto) {
        if (dark) CustomKeycapColor.Charcoal else CustomKeycapColor.White
    } else {
        keycapColor
    }
    val keyAlpha = (opacityPercent.coerceIn(CustomKeycapOpacity.MIN, CustomKeycapOpacity.MAX) / 100f)
    val fnAlpha = (keyAlpha + 0.05f).coerceAtMost(0.96f)
    val spaceAlpha = (keyAlpha - 0.28f).coerceAtLeast(0.28f)
    val fallbackGradient = if (dark) CustomPhotoFallbackDark else CustomPhotoFallbackLight
    val bgBase = fallbackGradient.colors.first()

    val isDarkKeycap = resolved == CustomKeycapColor.Charcoal
    if (isDarkKeycap) {
        val base = Color(0xFF232730)
        val fnBase = Color(0xFF181C24)
        return KeyboardColors(
            background = bgBase,
            key = base.copy(alpha = keyAlpha),
            functionKey = fnBase.copy(alpha = fnAlpha),
            pressedKey = Color(0xFF3E4554).copy(alpha = (keyAlpha + 0.12f).coerceAtMost(0.96f)),
            label = Color(0xFFF4F6FA),
            secondaryLabel = Color(0xFFBCC4D1),
            remembered = Color(0xFF91DF9A),
            rememberedChip = Color(0xDF1D3B23),
            rememberedChipMarked = Color(0xEB2A5132),
            keyShadow = Color(0x73000000),
            divider = Color(0x33FFFFFF),
            accent = Color(0xFF5DA6E8),
            onAccent = Color(0xFF0A1424),
            accentSoft = Color(0xDE274264),
            onAccentSoft = Color(0xFFD8ECFF),
            preview = Color(0xFF323742),
            gradient = fallbackGradient,
            style = KeyboardThemeStyle.CustomPhoto,
            keyBorder = Color(0x29FFFFFF),
            keyBorderWidth = 1.dp,
            spaceKeyColor = base.copy(alpha = spaceAlpha),
            enterKeyColor = Color(0xE02EB8A6),
            onEnterKey = Color(0xFF0B2320),
            barBackground = Color(0xA6141820),
            customBackground = photo.bitmap,
            customBottomLuminance = photo.bottomLuminance,
        )
    }

    val (keyRgb, fnRgb, pressRgb, labelCol, secCol, accentCol, enterCol) = when (resolved) {
        CustomKeycapColor.PiggyPink -> TintSpec(
            Color(0xFFFFDFE3), Color(0xFFF5C9CE), Color(0xFFEBACB4),
            Color(0xFF2B1418), Color(0xFF59343B), Color(0xFFC2384C), Color(0xEBDF5A68),
        )
        CustomKeycapColor.SkyBlue -> TintSpec(
            Color(0xFFDCEEFF), Color(0xFFC4E1FA), Color(0xFFA6D0F5),
            Color(0xFF102438), Color(0xFF354F69), Color(0xFF1D62B5), Color(0xEB2F7BD6),
        )
        CustomKeycapColor.MintTeal -> TintSpec(
            Color(0xFFD7F4EF), Color(0xFFBEE9E1), Color(0xFF9FDAD0),
            Color(0xFF0D2C28), Color(0xFF2B544E), Color(0xFF127A6C), Color(0xEB25A897),
        )
        CustomKeycapColor.MilkTea -> TintSpec(
            Color(0xFFF8ECE0), Color(0xFFEBD9C5), Color(0xFFDBC2A7),
            Color(0xFF2A1F16), Color(0xFF594738), Color(0xFF7D4B2A), Color(0xEB8D5836),
        )
        CustomKeycapColor.Lavender -> TintSpec(
            Color(0xFFECE2FA), Color(0xFFDCCDF2), Color(0xFFC7B2E8),
            Color(0xFF241736), Color(0xFF4F3E66), Color(0xFF6747AD), Color(0xEB7B58C2),
        )
        else -> TintSpec(
            Color(0xFFFFFFFF), Color(0xFFEBEFF4), Color(0xFFD4DBE3),
            Color(0xFF18191C), Color(0xFF4A4E57), Color(0xFF1E66B8), Color(0xEB2EB8A6),
        )
    }
    return KeyboardColors(
        background = bgBase,
        key = keyRgb.copy(alpha = keyAlpha),
        functionKey = fnRgb.copy(alpha = fnAlpha),
        pressedKey = pressRgb.copy(alpha = (keyAlpha + 0.12f).coerceAtMost(0.96f)),
        label = labelCol,
        secondaryLabel = secCol,
        remembered = Color(0xFF145926),
        rememberedChip = Color(0xE0CDF2DA),
        rememberedChipMarked = Color(0xECB0DFC1),
        keyShadow = Color(0x40000000),
        divider = Color(0x40000000),
        accent = accentCol,
        onAccent = Color(0xFFFFFFFF),
        accentSoft = Color(0xE6D4E5FA),
        onAccentSoft = Color(0xFF143C70),
        preview = keyRgb,
        gradient = fallbackGradient,
        style = KeyboardThemeStyle.CustomPhoto,
        keyBorder = Color(0xD9FFFFFF),
        keyBorderWidth = 1.dp,
        spaceKeyColor = keyRgb.copy(alpha = spaceAlpha),
        enterKeyColor = enterCol,
        onEnterKey = Color(0xFFFFFFFF),
        barBackground = keyRgb.copy(alpha = 0.78f),
        customBackground = photo.bitmap,
        customBottomLuminance = photo.bottomLuminance,
    )
}

private data class TintSpec(
    val key: Color,
    val fn: Color,
    val pressed: Color,
    val label: Color,
    val secondary: Color,
    val accent: Color,
    val enter: Color,
)

/** 根據完整鍵盤外觀設定（包括自訂相片的鍵帽配色與不透明度）取得顏色。 */
internal fun KeyboardSettings.colors(
    dark: Boolean,
    photo: CustomBackgroundState = CustomBackgroundState(),
): KeyboardColors = if (theme == KeyboardTheme.CustomPhoto) {
    customPhotoColors(dark, customKeycapColor, customKeycapOpacity, photo)
} else {
    theme.colors(dark)
}

/** theme 的淺色或深色那組顏色。 */
internal fun KeyboardTheme.colors(dark: Boolean): KeyboardColors {
    if (this == KeyboardTheme.CustomPhoto) return customPhotoColors(dark)
    val palette = when (this) {
        KeyboardTheme.JetPiggySticker -> JetPiggyStickerPalette
        KeyboardTheme.JetPiggyCloudSea -> JetPiggyCloudSeaPalette
        KeyboardTheme.CustomPhoto -> error("handled above")
        KeyboardTheme.Default -> DefaultPalette
        KeyboardTheme.MilkTea -> MilkTeaPalette
        KeyboardTheme.Tram -> TramPalette
        KeyboardTheme.Harbour -> HarbourPalette
        KeyboardTheme.Sakura -> SakuraPalette
        KeyboardTheme.Neon -> NeonPalette
        KeyboardTheme.Sunset -> SunsetPalette
        KeyboardTheme.Aurora -> AuroraPalette
        KeyboardTheme.SeaSalt -> SeaSaltPalette
        KeyboardTheme.Holo -> HoloPalette
        KeyboardTheme.RedWhiteBlue -> RedWhiteBluePalette
        KeyboardTheme.ChaChaanTeng -> ChaChaanTengPalette
        KeyboardTheme.TempleStreet -> TempleStreetPalette
        KeyboardTheme.TaiO -> TaiOPalette
        KeyboardTheme.Taro -> TaroPalette
        KeyboardTheme.Matcha -> MatchaPalette
        KeyboardTheme.MangoSago -> MangoSagoPalette
        KeyboardTheme.BlackSesame -> BlackSesamePalette
        KeyboardTheme.DeepSea -> DeepSeaPalette
        KeyboardTheme.Maple -> MaplePalette
        KeyboardTheme.FirstSnow -> FirstSnowPalette
        KeyboardTheme.Beach -> BeachPalette
        KeyboardTheme.HighContrast -> HighContrastPalette
        KeyboardTheme.Ink -> InkPalette
        KeyboardTheme.Retro -> RetroPalette
        KeyboardTheme.Morandi -> MorandiPalette
    }
    return if (dark) palette.dark else palette.light
}

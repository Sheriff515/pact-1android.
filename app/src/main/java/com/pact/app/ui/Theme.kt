package com.pact.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

object PactColors {
    val Navy = Color(0xFF050A16)
    val Panel = Color(0xFF101B30)
    val PanelHigh = Color(0xFF16253F)
    val Border = Color(0xFF22324D)
    val Blue = Color(0xFF159BFF)
    val Cyan = Color(0xFF35D7FF)
    val Silver = Color(0xFFC9D3E3)
    val White = Color(0xFFF5F8FF)
    val Muted = Color(0xFF9EACC3)
    val Good = Color(0xFF3DDC97)
    val Warn = Color(0xFFFFB547)
    val Bad = Color(0xFFFF5C6C)
}

@Composable
fun PactTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = PactColors.Blue, secondary = PactColors.Cyan, tertiary = PactColors.Silver,
            background = PactColors.Navy, surface = PactColors.Panel, surfaceVariant = PactColors.PanelHigh,
            onPrimary = Color.White, onBackground = PactColors.White, onSurface = PactColors.White,
            onSurfaceVariant = PactColors.Muted, error = PactColors.Bad, outline = PactColors.Border
        ),
        content = content
    )
}

@Composable
fun PactBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF071329), PactColors.Navy, Color.Black))),
        content = content
    )
}

@Composable
fun PactCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = if (onClick != null) modifier.clickable { onClick() } else modifier
    Surface(
        modifier = m.fillMaxWidth(), color = PactColors.Panel, shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, PactColors.Border)
    ) { Column(Modifier.padding(16.dp), content = content) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), color = PactColors.Silver, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp, modifier = modifier.padding(top = 18.dp, bottom = 8.dp, start = 4.dp))
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = PactColors.Blue, contentColor = Color.White,
            disabledContainerColor = PactColors.PanelHigh, disabledContentColor = PactColors.Muted)
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().height(50.dp),
        shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Color(0xFF34445E)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = PactColors.White)
    ) { Text(text, fontWeight = FontWeight.Medium, fontSize = 15.sp) }
}

@Composable
fun SmallButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = modifier.height(40.dp), shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = PactColors.Blue, contentColor = Color.White)
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = PactColors.White, unfocusedTextColor = PactColors.White,
    focusedBorderColor = PactColors.Blue, unfocusedBorderColor = Color(0xFF34445E),
    focusedLabelColor = PactColors.Cyan, unfocusedLabelColor = PactColors.Muted, cursorColor = PactColors.Cyan
)

enum class Level { GOOD, WARN, BAD, OFF }

@Composable
fun StatusDot(level: Level, size: Int = 12) {
    val c = when (level) { Level.GOOD -> PactColors.Good; Level.WARN -> PactColors.Warn; Level.BAD -> PactColors.Bad; Level.OFF -> PactColors.Muted }
    Box(Modifier.size(size.dp).background(c, CircleShape))
}

@Composable
fun StatusRow(title: String, detail: String, level: Level, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusDot(level)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = PactColors.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(detail, color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (action != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            SmallButton(action, onClick = onAction)
        }
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = PactColors.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = PactColors.Blue, checkedThumbColor = Color.White,
                uncheckedTrackColor = PactColors.PanelHigh, uncheckedThumbColor = PactColors.Muted)
        )
    }
}

@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = PactColors.White) }
        } else Spacer(Modifier.width(12.dp))
        Text(title, color = PactColors.White, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun InfoNote(text: String, level: Level = Level.OFF) {
    val c = when (level) { Level.WARN -> PactColors.Warn; Level.BAD -> PactColors.Bad; Level.GOOD -> PactColors.Good; else -> PactColors.Muted }
    Surface(color = c.copy(alpha = 0.10f), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, c.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()) {
        Text(text, color = PactColors.Silver, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(12.dp))
    }
}

@Composable
fun rememberNow(intervalMs: Long = 1000): State<Long> =
    produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(intervalMs) }
    }

fun formatCountdown(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

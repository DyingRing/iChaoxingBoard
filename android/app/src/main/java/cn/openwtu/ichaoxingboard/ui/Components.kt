package cn.openwtu.ichaoxingboard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.openwtu.ichaoxingboard.data.TaskItem
import cn.openwtu.ichaoxingboard.ui.theme.BrandAmber
import cn.openwtu.ichaoxingboard.ui.theme.BrandAmberSoft
import cn.openwtu.ichaoxingboard.ui.theme.BrandIndigo
import cn.openwtu.ichaoxingboard.ui.theme.BrandIndigoSoft
import cn.openwtu.ichaoxingboard.ui.theme.BrandMint
import cn.openwtu.ichaoxingboard.ui.theme.BrandMintSoft
import cn.openwtu.ichaoxingboard.ui.theme.BrandRose
import cn.openwtu.ichaoxingboard.ui.theme.BrandRoseSoft
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun formatDate(iso: String?): String {
    if (iso.isNullOrBlank()) return "无截止时间"
    return runCatching {
        val dt = Instant.parse(iso).atZone(ZoneId.of("Asia/Shanghai")).toLocalDateTime()
        dt.format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
    }.getOrElse { iso }
}

fun formatLocalDateTime(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return runCatching {
        Instant.parse(iso).atZone(ZoneId.of("Asia/Shanghai")).toLocalDateTime()
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }.getOrElse { iso }
}

fun formatTime(iso: String?): String =
    if (iso.isNullOrBlank()) "" else runCatching {
        Instant.parse(iso).atZone(ZoneId.of("Asia/Shanghai")).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
    }.getOrElse { "" }

fun countdownLabel(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val deadline = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    val diff = Duration.between(Instant.now(), deadline)
    val minutes = diff.toMinutes()
    return when {
        minutes < 0 -> "已逾期 ${(-minutes / 60).coerceAtLeast(1)} 小时"
        minutes < 60 -> "还剩 ${minutes.coerceAtLeast(0)} 分钟"
        minutes < 1440 -> "还剩 ${minutes / 60} 小时"
        else -> "还剩 ${minutes / 1440} 天"
    }
}

fun kindColor(kind: String): Color = when (kind) {
    "exam" -> BrandAmber
    "homework" -> BrandIndigo
    "chapter" -> BrandMint
    "activity", "live" -> Color(0xFF7A4AE2)
    "notice" -> Color(0xFF596579)
    else -> Color(0xFF7A4AE2)
}

fun kindSoftColor(kind: String): Color = when (kind) {
    "exam" -> BrandAmberSoft
    "homework" -> BrandIndigoSoft
    "chapter" -> BrandMintSoft
    "activity", "live" -> Color(0xFFF0E9FF)
    "notice" -> Color(0xFFEDF0F5)
    else -> Color(0xFFF0E9FF)
}

fun statusColor(status: String): Color = when (status) {
    "completed" -> BrandMint
    "running", "queued" -> BrandIndigo
    "awaiting_interaction", "awaiting_submit", "manual_required" -> BrandAmber
    "failed" -> BrandRose
    else -> Color(0xFF697386)
}

@Composable
fun Pill(text: String, background: Color, foreground: Color, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(50), color = background) {
        Text(
            text, color = foreground, style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun RoundGlyph(symbol: String, background: Color, foreground: Color, size: Dp = 42.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Text(symbol, color = foreground, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val clickable = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Surface(
        modifier.then(clickable),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.62f)),
        shadowElevation = 1.dp,
        content = content,
    )
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier, accent: Color = BrandIndigo, hint: String = "") {
    AppCard(modifier) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.size(6.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
fun SectionTitle(title: String, subtitle: String = "", action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null && onAction != null) TextButton(onClick = onAction, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
            Text(action, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun EmptyState(symbol: String, title: String, subtitle: String) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 26.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            RoundGlyph(symbol, MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f), MaterialTheme.colorScheme.primary, 48.dp)
            Spacer(Modifier.size(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun TaskCard(
    task: TaskItem,
    onClick: () -> Unit,
    onToggle: (() -> Unit)? = null,
    onAuto: (() -> Unit)? = null,
    showAuto: Boolean = true,
) {
    AppCard(Modifier.fillMaxWidth().padding(vertical = 5.dp), onClick = onClick) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onToggle != null) {
                Checkbox(
                    checked = task.completed, onCheckedChange = { onToggle() },
                    colors = CheckboxDefaults.colors(checkedColor = kindColor(task.kind), uncheckedColor = MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(34.dp),
                )
            } else {
                Box(Modifier.size(width = 4.dp, height = 42.dp).clip(RoundedCornerShape(50)).background(kindColor(task.kind)))
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(task.kindLabel, kindSoftColor(task.kind), kindColor(task.kind))
                    if (task.completed && task.score != null) Pill("${task.score} 分", BrandMintSoft, BrandMint)
                    if (!task.completed && task.deadline != null) {
                        val urgent = runCatching { Instant.parse(task.deadline).isBefore(Instant.now().plusSeconds(86400)) }.getOrDefault(false)
                        Pill(
                            countdownLabel(task.deadline),
                            if (urgent) BrandRoseSoft else MaterialTheme.colorScheme.surfaceVariant,
                            if (urgent) BrandRose else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.size(7.dp))
                Text(task.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.size(4.dp))
                Text(
                    listOf(task.courseName, task.deadline?.let { formatDate(it) } ?: "", task.status).filter { it.isNotBlank() }.joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (showAuto && onAuto != null && !task.completed && task.kind in listOf("chapter", "homework", "exam")) {
                Spacer(Modifier.width(8.dp))
                Surface(onClick = onAuto, shape = CircleShape, color = kindSoftColor(task.kind)) {
                    Text("AI", modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp), color = kindColor(task.kind), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

fun dateLabel(): String = Instant.now().atZone(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA))
fun shortDateLabel(): String = Instant.now().atZone(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ofPattern("M月d日"))

package com.mysh.turkish.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.HeartBroken
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mysh.turkish.AppState
import com.mysh.turkish.BuildConfig
import com.mysh.turkish.ui.components.BrandLogo
import com.mysh.turkish.ui.components.Chip
import com.mysh.turkish.ui.components.FocusableSurface
import com.mysh.turkish.ui.components.GlassCard
import com.mysh.turkish.ui.components.GlowProgressBar
import com.mysh.turkish.ui.components.SamrToast
import com.mysh.turkish.ui.components.SectionHeader
import com.mysh.turkish.ui.theme.Blue
import com.mysh.turkish.ui.theme.FocusGradient
import com.mysh.turkish.ui.theme.Hairline
import com.mysh.turkish.ui.theme.Success
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextMuted
import com.mysh.turkish.ui.theme.TextPrimary
import com.mysh.turkish.ui.theme.TextSecondary

/**
 * Settings: a brand header with status and version, a row of large focusable
 * action tiles, then device identity and update details in glass cards.
 */
@Composable
fun SettingsScreen(
    shortId: String?,
    hardwareId: String,
    checkingForUpdate: Boolean,
    onCheckForUpdate: () -> Unit,
    onClearCache: () -> Unit,
    onClearContinueWatching: () -> Unit,
    onClearFavorites: () -> Unit,
) {
    val gate by AppState.gate.collectAsState()
    val connected = gate.raw.isNotBlank() || shortId != null
    var toast by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 44.dp, vertical = 30.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            // ---- header ----
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "الإعدادات",
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = TextPrimary,
                    )
                    Text(
                        text = "تحكّم في جهازك وبياناتك والتحديثات",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(connected = connected)
                    Chip(text = "v${BuildConfig.VERSION_NAME} · ${BuildConfig.VERSION_CODE}")
                }
            }

            // ---- action tiles ----
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ActionTile(
                    icon = Icons.Filled.SystemUpdate,
                    title = if (checkingForUpdate) "جارٍ الفحص…" else "فحص التحديثات",
                    description = "ابحث عن إصدار أحدث",
                    busy = checkingForUpdate,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onCheckForUpdate()
                        toast = "جارٍ فحص التحديثات"
                    },
                )
                ActionTile(
                    icon = Icons.Filled.CleaningServices,
                    title = "مسح الكاش",
                    description = "تحرير المساحة وتحديث الصور",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onClearCache()
                        toast = "تم مسح الكاش"
                    },
                )
                ActionTile(
                    icon = Icons.Filled.History,
                    title = "مسح المتابعة",
                    description = "إزالة «متابعة المشاهدة»",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onClearContinueWatching()
                        toast = "تم مسح متابعة المشاهدة"
                    },
                )
                ActionTile(
                    icon = Icons.Filled.HeartBroken,
                    title = "مسح المفضلة",
                    description = "إزالة كل المسلسلات المحفوظة",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onClearFavorites()
                        toast = "تم مسح المفضلة"
                    },
                )
            }

            // ---- info cards ----
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DeviceCard(shortId = shortId, hardwareId = hardwareId, modifier = Modifier.weight(1.3f))
                UpdateCard(
                    available = gate.updateAvailable && gate.updateVersionCode > BuildConfig.VERSION_CODE,
                    versionCode = gate.updateVersionCode,
                    mandatory = gate.updateMandatory,
                    notes = gate.updateNotes,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BrandLogo(markSize = 28, textSize = 20)
                Text(
                    text = "تجربة مشاهدة سينمائية على تلفزيونك",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }
        SamrToast(message = toast, onHidden = { toast = null })
    }
}

@Composable
private fun StatusBadge(connected: Boolean) {
    val color = if (connected) Success else Color(0xFFF59E0B)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(
            text = if (connected) "متصل" else "جارٍ الاتصال",
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
private fun DeviceCard(shortId: String?, hardwareId: String, modifier: Modifier = Modifier) {
    GlassCard(modifier = modifier) {
        CardTitle(icon = Icons.Filled.Tv, title = "الجهاز")
        Spacer(Modifier.height(16.dp))
        Text(text = "المعرّف القصير", style = MaterialTheme.typography.labelMedium, color = TextMuted)
        Text(
            text = shortId ?: "غير متوفر",
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
            color = Teal,
        )
        Divider()
        InfoLine(icon = Icons.Filled.Fingerprint, label = "Hardware ID", value = hardwareId)
        Divider()
        InfoLine(
            icon = Icons.Filled.Memory,
            label = "طراز الجهاز",
            value = listOf(android.os.Build.MANUFACTURER, android.os.Build.MODEL)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" "),
        )
    }
}

@Composable
private fun UpdateCard(available: Boolean, versionCode: Int, mandatory: Boolean, notes: String?, modifier: Modifier = Modifier) {
    GlassCard(modifier = modifier) {
        CardTitle(icon = Icons.Filled.SystemUpdate, title = "التحديثات")
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(12.dp).clip(CircleShape)
                    .background(if (available) (if (mandatory) Color(0xFFF59E0B) else Teal) else Success)
            )
            Text(
                text = when {
                    available && mandatory -> "تحديث إلزامي متاح ($versionCode)"
                    available -> "تحديث جديد متاح ($versionCode)"
                    else -> "أنت على أحدث إصدار"
                },
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (available && !notes.isNullOrBlank()) notes
            else "الإصدار الحالي ${BuildConfig.VERSION_NAME} (بناء ${BuildConfig.VERSION_CODE})",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ActionTile(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    FocusableSurface(
        onClick = onClick,
        modifier = modifier.height(150.dp),
        shape = RoundedCornerShape(20.dp),
        focusScale = 1.04f,
        glass = false,
        restingBorder = Color.White.copy(alpha = 0.07f),
    ) { focused ->
        Column(
            Modifier
                .fillMaxSize()
                .background(
                    if (focused) FocusGradient
                    else Brush.linearGradient(listOf(Color(0xFF0F1A2E), Color(0xFF0B1528)))
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (focused) Color.White.copy(alpha = 0.18f) else Teal.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (focused) Color.White else Teal, modifier = Modifier.size(24.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (focused) Color.White.copy(alpha = 0.85f) else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (busy) {
                    Spacer(Modifier.height(6.dp))
                    GlowProgressBar(progress = null, modifier = Modifier.fillMaxWidth(), height = 3.dp)
                }
            }
        }
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .height(1.dp)
            .background(Hairline)
    )
}

@Composable
private fun CardTitle(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(FocusGradient),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Text(text = title, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
    }
}

@Composable
private fun InfoLine(icon: ImageVector, label: String, value: String, highlight: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextMuted)
            Text(
                text = value,
                style = if (highlight) MaterialTheme.typography.headlineSmall
                else MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (highlight) Teal else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}


package com.cleanhome.tv.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.cleanhome.tv.core.safely
import com.cleanhome.tv.net.NetKind
import com.cleanhome.tv.net.NetState
import com.cleanhome.tv.weather.Weather
import com.cleanhome.tv.weather.WeatherCodes
import com.cleanhome.tv.weather.WeatherRepository
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SOFT_SHADOW = Shadow(Color.Black.copy(alpha = 0.28f), Offset(0f, 2f), 18f)

/** Top of the home screen: clock and date on the left; round buttons and the weather card on the right. */
@Composable
fun Header(
    showSearch: Boolean,
    net: NetState,
    weather: Weather?,
    onSearch: () -> Unit,
    onNetwork: () -> Unit,
    onSettings: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        ClockAndDate()
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                if (showSearch) GlassIconButton(HomeIcons.Mic, "Search", onSearch)
                NetworkPill(net, onNetwork)
                GlassIconButton(HomeIcons.Gear, "Settings", onSettings)
                GlassIconButton(HomeIcons.Sliders, "CleanHome options", onOptions)
            }
            WeatherCard(weather)
        }
    }
}

@Composable
private fun ClockAndDate() {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L + 50)
        }
    }
    val is24 = remember(now) { safely("24h", false) { DateFormat.is24HourFormat(context) } }
    val date = Date(now)
    val time = remember(now, is24) { SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.getDefault()).format(date) }
    val ampm = remember(now, is24) { if (is24) "" else SimpleDateFormat("a", Locale.getDefault()).format(date).uppercase() }
    val day = remember(now) {
        safely("date", "") {
            SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), Locale.getDefault()).format(date)
        }
    }
    Column(Modifier.offset(y = (-6).dp)) {
        Row {
            Text(
                time,
                style = TextStyle(fontSize = 86.sp, lineHeight = 86.sp, fontWeight = FontWeight.Thin, letterSpacing = (-1.5).sp, shadow = SOFT_SHADOW,
                    platformStyle = PlatformTextStyle(includeFontPadding = false)),
                color = Color.White,
                modifier = Modifier.alignByBaseline(),
            )
            if (ampm.isNotEmpty()) {
                Text(
                    ampm,
                    style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Light, shadow = SOFT_SHADOW),
                    color = Color.White.copy(alpha = 0.88f),
                    modifier = Modifier.alignByBaseline().padding(start = 6.dp),
                )
            }
        }
        Text(
            day,
            style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Normal, shadow = SOFT_SHADOW),
            color = Color.White.copy(alpha = 0.94f),
            modifier = Modifier.padding(top = 2.dp, start = 2.dp),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlassButtonSurface(onClick: () -> Unit, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Palette.pillFocused, focusedContentColor = Palette.onPillFocused,
        ),
        modifier = modifier,
    ) { content() }
}

@Composable
private fun GlassIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    GlassPane(Modifier.size(38.dp), cornerRadius = 19.dp) {
        GlassButtonSurface(onClick, CircleShape, Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = description, modifier = Modifier.size(17.dp))
            }
        }
    }
}

@Composable
private fun NetworkPill(net: NetState, onClick: () -> Unit) {
    val (icon, label) = when (net.kind) {
        NetKind.WIFI -> HomeIcons.Wifi to (net.ssid ?: "Wi-Fi")
        NetKind.ETHERNET -> HomeIcons.Ethernet to "Ethernet"
        NetKind.OTHER -> HomeIcons.Wifi to "Connected"
        NetKind.OFFLINE -> HomeIcons.WifiOff to "Offline"
    }
    GlassPane(Modifier.height(38.dp), cornerRadius = 19.dp) {
        GlassButtonSurface(onClick, RoundedCornerShape(19.dp), Modifier.fillMaxHeight()) {
            Row(Modifier.fillMaxHeight().padding(start = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(7.dp))
                Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                if (net.kind == NetKind.WIFI) {
                    Spacer(Modifier.width(7.dp))
                    SignalBars(net.level)
                }
            }
        }
    }
}

@Composable
private fun SignalBars(level: Int) {
    val color = LocalContentColor.current
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(11.dp)) {
        listOf(3.5f, 6f, 8.5f, 11f).forEachIndexed { i, h ->
            Box(Modifier.width(2.5.dp).height(h.dp).alpha(if (i < level) 1f else 0.3f).background(color, RoundedCornerShape(1.dp)))
        }
    }
}

@Composable
private fun WeatherCard(weather: Weather?) {
    GlassPane(Modifier.width(500.dp).height(80.dp), cornerRadius = 16.dp) {
        if (weather == null) {
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.Center) {
                Text(WeatherRepository.CITY, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
                Text("Weather not available yet", fontSize = 11.sp, color = Color.White.copy(alpha = 0.75f))
            }
            return@GlassPane
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(222.dp)) {
                WeatherIcon(WeatherCodes.sky(weather.code), weather.isDay, 39.dp)
                Spacer(Modifier.width(9.dp))
                Text("${weather.temp}°", fontSize = 40.sp, fontWeight = FontWeight.ExtraLight, color = Color.White, letterSpacing = (-1).sp)
                Spacer(Modifier.width(9.dp))
                Column {
                    Text(WeatherCodes.label(weather.code, weather.isDay), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1)
                    Text("H ${weather.high}° · L ${weather.low}°", fontSize = 10.5.sp, color = Color.White.copy(alpha = 0.82f))
                    Text(WeatherRepository.CITY, fontSize = 10.5.sp, color = Color.White.copy(alpha = 0.82f))
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.width(1.dp).height(48.dp).background(Color.White.copy(alpha = 0.22f)))
            Row(Modifier.weight(1f).padding(start = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                weather.days.take(6).forEach { d ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(34.dp)) {
                        Text(dayLabel(d.date), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.78f), letterSpacing = 0.3.sp)
                        WeatherIcon(WeatherCodes.sky(d.code), true, 20.dp, Modifier.padding(vertical = 2.dp))
                        Text("${d.high}°", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
                        Text("${d.low}°", fontSize = 9.5.sp, color = Color.White.copy(alpha = 0.62f))
                    }
                }
            }
        }
    }
}

private fun dayLabel(iso: String): String = safely("day label", "") {
    LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())).uppercase().take(3)
}

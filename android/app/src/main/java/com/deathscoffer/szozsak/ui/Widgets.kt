package com.deathscoffer.szozsak.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deathscoffer.szozsak.R
import com.deathscoffer.szozsak.game.Board
import com.deathscoffer.szozsak.game.Stats
import com.deathscoffer.szozsak.game.resultsHeadline
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun Toast(message: String) {
    Box(Modifier.background(Palette.text, RoundedCornerShape(6.dp)).padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text(message, color = Palette.background, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
fun PrimaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick,
        modifier,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.green, contentColor = Palette.text, disabledContainerColor = Palette.grey, disabledContentColor = Palette.muted),
    ) { Text(label, fontWeight = FontWeight.Bold) }
}

@Composable
fun SecondaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Palette.text, onClick: () -> Unit) {
    OutlinedButton(
        onClick,
        modifier,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color, disabledContentColor = Palette.muted),
    ) { Text(label, fontWeight = FontWeight.Bold) }
}

@Composable
fun SmallButton(label: String, onClick: () -> Unit) {
    Button(
        onClick,
        shape = RoundedCornerShape(6.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.green, contentColor = Palette.text),
    ) { Text(label.uppercase(), fontWeight = FontWeight.Bold, fontSize = 13.sp) }
}

@Composable
fun ErrorText(message: String, modifier: Modifier = Modifier) {
    if (message.isNotEmpty()) Text(message, color = Palette.danger, textAlign = TextAlign.Center, modifier = modifier.padding(vertical = 4.dp))
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, color = Palette.muted, textAlign = TextAlign.Center, fontSize = 14.sp, modifier = modifier.padding(vertical = 4.dp))
}

@Composable
fun Heading(text: String) {
    Text(text, color = Palette.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
}

/** The icons of the website's header, from the same SVG paths. */
object Icons {
    private fun icon(path: String): ImageVector = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(PathParser().parsePathString(path).toNodes(), fill = androidx.compose.ui.graphics.SolidColor(Color.White))
        .build()

    val home = icon("M12 3 2 12h3v8h5v-6h4v6h5v-8h3L12 3z")
    val chart = icon("M4 20h4V10H4v10zm6 0h4V4h-4v16zm6 0h4v-7h-4v7z")
    val invite = icon("M15 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm-9-2V7H4v3H1v2h3v3h2v-3h3v-2H6zm9 4c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z")
    val person = icon("M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z")
    val help = icon("M11 18h2v-2h-2v2zm1-16C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8zm0-14c-2.21 0-4 1.79-4 4h2c0-1.1.9-2 2-2s2 .9 2 2c0 2-3 1.75-3 5h2c0-2.25 3-2.5 3-5 0-2.21-1.79-4-4-4z")
    val soundOn = icon("M4 9v6h4l5 4V5L8 9H4z M16 8.5v7a4 4 0 0 0 0-7z M16 4v2a6 6 0 0 1 0 12v2a8 8 0 0 0 0-16z")
    val soundOff = icon("M4 9v6h4l5 4V5L8 9H4z M15.3 9.7l1.4-1.4 2.3 2.3 2.3-2.3 1.4 1.4-2.3 2.3 2.3 2.3-1.4 1.4-2.3-2.3-2.3 2.3-1.4-1.4 2.3-2.3z")
}

@Composable
fun HeaderButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick) { Icon(icon, contentDescription = label, tint = Palette.text) }
}

/** The bar on top: home on the left, the title with the puzzle number or the match clock, buttons on the right. */
@Composable
fun Header(onHome: (() -> Unit)?, detail: String?, clock: String?, clockLow: Boolean, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onHome != null) HeaderButton(Icons.home, "Főoldal", onHome) else Spacer(Modifier.width(8.dp))
        androidx.compose.foundation.Image(painterResource(R.mipmap.ic_launcher), contentDescription = null, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(8.dp))
        Text("Szózsák", color = Palette.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        detail?.let { Text("  $it", color = Palette.muted, fontSize = 16.sp) }
        clock?.let { Text("  $it", color = if (clockLow) Palette.danger else Palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.weight(1f))
        actions()
    }
}

/** Two or more tabs over one area. */
@Composable
fun <T> Tabs(tabs: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((tab, label) in tabs) {
            val active = tab == selected
            TextButton(
                { onSelect(tab) },
                Modifier.weight(1f).background(if (active) Palette.raised else Color.Transparent, RoundedCornerShape(8.dp)),
            ) { Text(label, color = if (active) Palette.text else Palette.muted, fontWeight = FontWeight.Bold) }
        }
    }
}

/** The stats window after the daily game. */
@Composable
fun StatsDialog(board: Board, stats: Stats, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.surface,
        titleContentColor = Palette.text,
        textContentColor = Palette.text,
        title = { Text("Statisztika", fontWeight = FontWeight.Bold) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(resultsHeadline(board), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Figure(stats.played.toString(), "Játszott")
                    Figure("${stats.winRate}%", "Nyerési arány")
                    Figure(stats.currentStreak.toString(), "Jelenlegi sorozat")
                    Figure(stats.longestStreak.toString(), "Leghosszabb sorozat")
                }
                Spacer(Modifier.height(12.dp))
                Text("Sorozat: egymást követő napok, mindegyik nyerve.", color = Palette.muted, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Bezár", color = Palette.text) } },
    )
}

@Composable
private fun Figure(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(62.dp)) {
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Palette.text)
        Text(label, fontSize = 11.sp, color = Palette.muted, textAlign = TextAlign.Center)
    }
}

private class Spark(val x: Float, val y: Float, val angle: Float, val speed: Float, val color: Color)

/** Bursts of sparks over the screen for a win. Each new `launch` value fires again. It never takes a tap. */
@Composable
fun Fireworks(launch: Int) {
    if (launch == 0) return
    val progress = remember(launch) { Animatable(0f) }
    val sparks = remember(launch) {
        val colors = listOf(Palette.green, Palette.yellow, Color(0xFFE85D75), Color(0xFF5DA9E8), Palette.text)
        List(5) { burst ->
            val x = Random.nextFloat() * 0.7f + 0.15f
            val y = Random.nextFloat() * 0.35f + 0.15f
            val color = colors[burst % colors.size]
            List(28) { Spark(x, y, (it / 28f) * 6.283f, Random.nextFloat() * 0.5f + 0.5f, color) }
        }.flatten()
    }
    LaunchedEffect(launch) { progress.animateTo(1f, tween(1600, easing = LinearEasing)) }
    if (progress.value >= 1f) return
    Canvas(Modifier.fillMaxSize()) {
        val t = progress.value
        val reach = size.minDimension * 0.28f
        for (spark in sparks) {
            val distance = reach * spark.speed * (1 - (1 - t) * (1 - t))
            val center = Offset(size.width * spark.x + cos(spark.angle) * distance, size.height * spark.y + sin(spark.angle) * distance + t * t * 80f)
            drawCircle(spark.color.copy(alpha = 1f - t), radius = 5f * (1f - t * 0.6f), center = center)
        }
    }
}

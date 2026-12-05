package fr.soaresden.diallo.wear

import android.content.Context
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.*
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Green = Color(0xFF22C55E)
private val Red = Color(0xFFEF4444)

class WearActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.ensureLoaded(this)
        Store.fetch(this)
        setContent { MaterialTheme { App() } }
    }

    override fun onResume() { super.onResume(); Store.markSeen(this) }
}

/** Demande au téléphone de passer l'appel (c'est lui qui appelle, la montre sert de télécommande). */
private fun call(ctx: Context, number: String) {
    if (number.isBlank()) return
    val app = ctx.applicationContext
    Toast.makeText(app, app.getString(R.string.calling), Toast.LENGTH_SHORT).show()
    Thread {
        val ok = Store.sendToPhone(app, Store.CALL, number.toByteArray())
        if (!ok) android.os.Handler(android.os.Looper.getMainLooper()).post {
            Toast.makeText(app, app.getString(R.string.unreachable), Toast.LENGTH_LONG).show()
        }
    }.start()
}

@Composable
private fun App() {
    val nav = rememberSwipeDismissableNavController()
    SwipeDismissableNavHost(navController = nav, startDestination = "home") {
        composable("home") { Home(onPad = { nav.navigate("pad") }) }
        composable("pad") { Pad(onResults = { nav.navigate("results/$it") }) }
        composable("results/{q}") { Results(it.arguments?.getString("q") ?: "") }
    }
}

/* ---------------------------------------------------------------- Accueil : clavier, rappeler, récents */

@Composable
private fun Home(onPad: () -> Unit) {
    val ctx = LocalContext.current
    val recents by Store.recents
    val loaded by Store.loaded
    val state = rememberScalingLazyListState()
    val fmt = remember { SimpleDateFormat("EEE HH:mm", Locale.getDefault()) }
    val list = remember(recents) { recents.distinctBy { it.number.filter { c -> c.isDigit() }.takeLast(9) }.take(30) }
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(scalingLazyListState = state) }) {
        ScalingLazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
            item {
                Chip(onClick = onPad, label = { Text(stringResource(R.string.keypad)) },
                    icon = { Text("⌨️", fontSize = 18.sp) }, modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.primaryChipColors())
            }
            list.firstOrNull()?.let { last ->
                item {
                    Chip(onClick = { call(ctx, last.number) },
                        label = { Text(stringResource(R.string.call_back, last.display), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        icon = { Icon(Icons.Filled.Call, null, tint = Color.White) }, modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.chipColors(backgroundColor = Green, contentColor = Color.White))
                }
            }
            item { ListHeader { Text(stringResource(R.string.recents)) } }
            if (!loaded) item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.open_phone), textAlign = TextAlign.Center, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    CompactChip(onClick = { Store.fetch(ctx) }, label = { Text(stringResource(R.string.refresh)) },
                        icon = { Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(ChipDefaults.SmallIconSize)) })
                }
            }
            list.forEach { r ->
                item {
                    val kind = stringResource(when { r.missed -> R.string.missed; r.type == 2 -> R.string.outgoing; else -> R.string.incoming })
                    Chip(onClick = { call(ctx, r.number) },
                        label = { Text(r.display, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (r.missed) Red else Color.Unspecified) },
                        secondaryLabel = { Text("$kind · " + fmt.format(Date(r.date)), maxLines = 1) },
                        modifier = Modifier.fillMaxWidth(), colors = ChipDefaults.secondaryChipColors())
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- Clavier T9 */

private val KEYS = listOf("1" to "", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ")

@Composable
private fun Pad(onResults: (String) -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var typed by rememberSaveable { mutableStateOf("") }
    val found = remember(typed, Store.contacts.value) { Store.match(typed) }
    fun press(d: String) { if (typed.length < 20) typed += d; view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }

    Column(Modifier.fillMaxSize().background(Color.Black).padding(top = 22.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // ligne du haut : ce qui est tapé, et le meilleur contact (touche pour voir la liste)
        Text(if (typed.isEmpty()) stringResource(R.string.keypad) else typed, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, color = if (typed.isEmpty()) Color.Gray else Color.White)
        Text(
            when { typed.isEmpty() -> " "; found.isEmpty() -> stringResource(R.string.no_match)
                   found.size == 1 -> found[0].name; else -> found[0].name + "  +" + (found.size - 1) },
            fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Green,
            modifier = Modifier.width(130.dp).clickable(enabled = typed.isNotEmpty()) { onResults(typed) }, textAlign = TextAlign.Center)
        Spacer(Modifier.height(3.dp))
        (KEYS.chunked(3) + listOf(listOf("⌫" to "", "0" to "+", "✓" to ""))).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(vertical = 1.5.dp)) {
                row.forEach { (k, sub) ->
                    val bg = when (k) { "✓" -> Green; "⌫" -> Color(0xFF3A3A3A); else -> Color(0xFF262626) }
                    Box(Modifier.size(width = 48.dp, height = 34.dp).clip(RoundedCornerShape(17.dp)).background(bg)
                        .clickable {
                            when (k) {
                                "⌫" -> { typed = typed.dropLast(1); view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
                                "✓" -> if (typed.isNotEmpty()) onResults(typed)
                                else -> press(k)
                            }
                        }, contentAlignment = Alignment.Center) {
                        if (k == "✓") Icon(Icons.Filled.Call, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(k, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 15.sp)
                            if (sub.isNotEmpty()) Text(sub, fontSize = 7.sp, color = Color.LightGray, lineHeight = 7.sp)
                        }
                    }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- Résultats */

@Composable
private fun Results(typed: String) {
    val ctx = LocalContext.current
    val state = rememberScalingLazyListState()
    val found = remember(typed) { Store.match(typed) }
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(scalingLazyListState = state) }) {
        ScalingLazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
            item { ListHeader { Text(pluralCount(ctx, found.size)) } }
            if (typed.length >= 3) item {
                Chip(onClick = { call(ctx, typed) }, label = { Text(stringResource(R.string.call_x, typed), maxLines = 1) },
                    icon = { Icon(Icons.Filled.Call, null, tint = Color.White) }, modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.chipColors(backgroundColor = Green, contentColor = Color.White))
            }
            found.forEach { c ->
                item {
                    Chip(onClick = { call(ctx, c.number) },
                        label = { Text((if (c.fav) "⭐ " else "") + c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(listOf(c.label, c.number).filter { it.isNotBlank() }.joinToString(" · "), maxLines = 1) },
                        modifier = Modifier.fillMaxWidth(), colors = ChipDefaults.secondaryChipColors())
                }
            }
        }
    }
}

private fun pluralCount(ctx: Context, n: Int) = if (n == 0) ctx.getString(R.string.no_match) else ctx.getString(R.string.results, n)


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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.gestures.detectTapGestures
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
        composable("pad") { Pad() }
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

/* ---------------------------------------------------------------- Clavier T9 : touches à gauche, contacts à droite */

private val KEYS = listOf("1" to "", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ")

@Composable
private fun Pad() {
    val ctx = LocalContext.current
    val view = LocalView.current
    var typed by rememberSaveable { mutableStateOf("") }
    val contacts by Store.contacts
    // rien de tapé : favoris puis contacts les plus appelés
    val found = remember(typed, contacts) { if (typed.isEmpty()) Store.top() else Store.match(typed) }
    val list = rememberLazyListState()
    LaunchedEffect(typed) { list.scrollToItem(0) }
    fun tap() = view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        // écran rond : le clavier, centré en hauteur, reste dans le cercle
        val keyW = (maxWidth * 0.42f - 4.dp) / 3
        val keyH = keyW * 0.9f
        Text(if (typed.isEmpty()) stringResource(R.string.keypad) else typed, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, color = if (typed.isEmpty()) Color.Gray else Color.White,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = maxHeight * 0.11f))
        Column(Modifier.align(Alignment.CenterStart).padding(start = maxWidth * 0.08f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            (KEYS.chunked(3) + listOf(listOf("⌫" to "", "0" to "+", "✓" to ""))).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    row.forEach { (k, sub) ->
                        val bg = when (k) { "✓" -> Green; "⌫" -> Color(0xFF3A3A3A); else -> Color(0xFF262626) }
                        Box(Modifier.size(keyW, keyH).clip(RoundedCornerShape(keyH / 2)).background(bg)
                            .pointerInput(k) {
                                detectTapGestures(
                                    onTap = {
                                        when (k) {
                                            "⌫" -> { typed = typed.dropLast(1); tap() }
                                            "✓" -> if (typed.isNotEmpty()) call(ctx, typed)
                                            else -> if (typed.length < 20) { typed += k; tap() }
                                        }
                                    },
                                    // appui long : ⌫ efface tout, 0 donne +
                                    onLongPress = {
                                        when (k) {
                                            "⌫" -> { typed = ""; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
                                            "0" -> if (typed.length < 20) { typed += "+"; tap() }
                                        }
                                    })
                            }, contentAlignment = Alignment.Center) {
                            if (k == "✓") Icon(Icons.Filled.Call, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(k, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 14.sp)
                                if (sub.isNotEmpty()) Text(sub, fontSize = 6.5.sp, color = Color.LightGray, lineHeight = 6.5.sp)
                            }
                        }
                    }
                }
            }
        }
        LazyColumn(state = list,
            // hauteur du clavier : la liste défile dans la partie large de l'écran rond, rien n'est rogné par le bord
            modifier = Modifier.align(Alignment.CenterEnd).width(maxWidth * 0.48f).height(maxHeight * 0.64f).clip(RoundedCornerShape(10.dp)),
            contentPadding = PaddingValues(start = 4.dp, end = maxWidth * 0.09f),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (found.isEmpty()) item {
                Text(stringResource(if (typed.isEmpty()) R.string.open_phone else R.string.no_match), fontSize = 10.sp, color = Color.Gray, lineHeight = 12.sp)
            }
            items(found) { c ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF1C1C1C))
                    .clickable { call(ctx, c.number) }.padding(horizontal = 6.dp, vertical = 3.dp)) {
                    Text((if (c.fav) "⭐" else "") + c.name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 13.sp)
                    Text(c.number, fontSize = 9.5.sp, color = Green, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 11.sp)
                }
            }
        }
    }
}

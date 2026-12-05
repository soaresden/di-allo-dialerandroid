package fr.soaresden.diallo.rec

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.soaresden.diallo.appVersion
import fr.soaresden.diallo.muted
import fr.soaresden.diallo.tr
import io.github.muntashirakon.adb.android.AdbMdns
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Di-Allô F : installe et met à jour l'appli montre depuis le téléphone, par le débogage sans fil de la montre
 * (même mécanisme que l'enregistrement des appels). Plus besoin d'ordinateur.
 * L'APK de la montre est pris dans la dernière publication GitHub (Di-Allo-montre-<version>.apk).
 */
internal object WatchInstaller {
    private const val API = "https://api.github.com/repos/soaresden/di-allo-dialerandroid/releases/latest"
    val status = mutableStateOf<String?>(null)
    val busy = mutableStateOf(false)
    /** Version annoncée par la montre (null : appli montre pas encore installée, ou montre jamais connectée). */
    val watchVersion = mutableStateOf<String?>(null)

    private fun prefs(c: Context) = c.getSharedPreferences("watch", Context.MODE_PRIVATE)
    fun paired(c: Context) = prefs(c).getBoolean("paired", false)
    fun lastAddress(c: Context) = prefs(c).getString("addr", "") ?: ""
    fun loadVersion(c: Context) { if (watchVersion.value == null) watchVersion.value = prefs(c).getString("version", null) }
    fun setVersion(c: Context, v: String) { if (v.isBlank()) return; prefs(c).edit().putString("version", v).apply(); watchVersion.value = v }

    private fun parse(hostPort: String): Pair<String, Int>? {
        val t = hostPort.trim().replace(" ", "")
        val i = t.lastIndexOf(':'); if (i <= 0) return null
        val port = t.substring(i + 1).toIntOrNull() ?: return null
        return t.substring(0, i) to port
    }

    /** Associe le téléphone à la montre (code à 6 chiffres affiché sur la montre). Hors fil principal. */
    fun pair(ctx: Context, hostPort: String, code: String): Boolean {
        val hp = parse(hostPort) ?: run { status.value = tr("⚠️ Adresse attendue sous la forme 192.168.1.50:41234"); return false }
        status.value = tr("Association…")
        return try {
            val m = AdbLauncher.Manager(ctx.applicationContext)
            if (!m.pair(hp.first, hp.second, code.trim())) throw IllegalStateException(tr("Code refusé"))
            prefs(ctx).edit().putBoolean("paired", true).putString("host", hp.first).apply()
            status.value = tr("✅ Montre associée")
            true
        } catch (t: Throwable) { status.value = "⚠️ " + (t.message ?: t.javaClass.simpleName); false }
    }

    /** Télécharge l'appli montre et l'installe (ou la met à jour). [hostPort] facultatif : sinon dernière adresse, sinon recherche sur le Wi-Fi. */
    fun install(ctx: Context, hostPort: String): Boolean {
        val app = ctx.applicationContext
        val m = AdbLauncher.Manager(app)
        try {
            status.value = tr("Téléchargement de l'appli montre…")
            val apk = download(app) ?: return false
            status.value = tr("Connexion à la montre…")
            if (!connect(app, m, hostPort)) {
                status.value = tr("⚠️ Montre injoignable : vérifie que son « Débogage sans fil » est activé et qu'elle est sur le même Wi-Fi")
                return false
            }
            status.value = tr("Installation sur la montre…")
            val st = m.openStream("exec:cmd package install -r -S ${apk.length()}")
            val out = st.openOutputStream()
            apk.inputStream().use { it.copyTo(out, 64 * 1024) }
            out.flush()
            val res = try { st.openInputStream().bufferedReader().readText() } catch (_: Throwable) { "" }
            try { st.close() } catch (_: Throwable) { }
            return if (res.contains("Success")) {
                status.value = tr("✅ Appli montre installée. Tu peux couper le débogage sans fil de la montre.")
                true
            } else { status.value = "⚠️ " + res.trim().ifEmpty { tr("Installation refusée") }; false }
        } catch (t: Throwable) {
            status.value = "⚠️ " + (t.message ?: t.javaClass.simpleName); return false
        } finally { try { m.disconnect() } catch (_: Throwable) { } }
    }

    private fun download(ctx: Context): File? = try {
        val c = (URL(API).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 15_000; setRequestProperty("Accept", "application/vnd.github+json") }
        val j = JSONObject(c.inputStream.bufferedReader().readText())
        val assets = j.optJSONArray("assets")
        var url: String? = null
        for (i in 0 until (assets?.length() ?: 0)) {
            val a = assets!!.getJSONObject(i); val n = a.optString("name")
            if (n.contains("montre", true) && n.endsWith(".apk")) { url = a.optString("browser_download_url"); break }
        }
        if (url == null) { status.value = tr("⚠️ Pas d'appli montre dans la dernière publication"); null }
        else File(ctx.cacheDir, "montre.apk").also { f -> URL(url).openStream().use { i -> f.outputStream().use { i.copyTo(it) } } }
    } catch (t: Throwable) { status.value = tr("⚠️ Téléchargement impossible : {0}", t.message ?: "?"); null }

    /** Adresse tapée, sinon la dernière qui a marché, sinon la montre annoncée sur le Wi-Fi (pas ce téléphone). */
    private fun connect(ctx: Context, m: AdbLauncher.Manager, typed: String): Boolean {
        fun tryAt(host: String, port: Int) = try { m.connect(host, port) } catch (_: Throwable) { false }
            .also { ok -> if (ok) prefs(ctx).edit().putString("addr", "$host:$port").putString("host", host).apply() }
        parse(typed)?.let { (h, p) -> if (tryAt(h, p)) return true }
        parse(lastAddress(ctx))?.let { (h, p) -> if (tryAt(h, p)) return true }
        val mine = ownAddresses()
        val wanted = prefs(ctx).getString("host", null)
        val found = ArrayList<Pair<InetAddress, Int>>()
        val latch = CountDownLatch(1)
        val md = AdbMdns(ctx, AdbMdns.SERVICE_TYPE_TLS_CONNECT) { addr, port ->
            if (addr != null && port > 0 && addr.hostAddress !in mine) synchronized(found) { found.add(addr to port); if (addr.hostAddress == wanted) latch.countDown() }
        }
        md.start()
        try { latch.await(8, TimeUnit.SECONDS) } finally { md.stop() }
        val list = synchronized(found) { found.sortedBy { if (it.first.hostAddress == wanted) 0 else 1 } }
        return list.any { (a, p) -> tryAt(a.hostAddress ?: return@any false, p) }
    }

    private fun ownAddresses(): Set<String> = try {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }.toSet() + "127.0.0.1"
    } catch (_: Throwable) { setOf("127.0.0.1") }
}

/** Réglages › Montre (Di-Allô F) : associer, installer, mettre à jour. */
@Composable
internal fun WatchSettings() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { WatchInstaller.loadVersion(ctx) }
    val status by WatchInstaller.status
    val busy by WatchInstaller.busy
    val ver by WatchInstaller.watchVersion
    var paired by remember { mutableStateOf(WatchInstaller.paired(ctx)) }
    var pairAddr by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var addr by remember { mutableStateOf(WatchInstaller.lastAddress(ctx)) }
    var repair by remember { mutableStateOf(false) }
    val phoneVer = remember { appVersion(ctx).removeSuffix("f") }
    fun bg(work: () -> Unit) { if (busy) return; WatchInstaller.busy.value = true; Thread { try { work() } finally { WatchInstaller.busy.value = false } }.start() }

    Text(
        when {
            ver == null -> tr("Appli montre pas encore installée (ou montre jamais connectée)")
            ver!!.startsWith(phoneVer) -> tr("⌚ Montre à jour : {0}", ver!!)
            else -> tr("⌚ Montre en {0} : mise à jour disponible", ver!!)
        }, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(10.dp))
    Text(tr("1. Sur la montre : Paramètres › Système › À propos › touche 7 fois « Numéro de build ». Puis Options pour les développeurs › Débogage sans fil : active-le."), fontSize = 12.5.sp, color = muted())
    Spacer(Modifier.height(8.dp))
    if (!paired || repair) {
        Text(tr("2. Touche « Associer un nouvel appareil » sur la montre, puis recopie l'adresse et le code affichés :"), fontSize = 12.5.sp, color = muted())
        OutlinedTextField(pairAddr, { pairAddr = it }, label = { Text(tr("Adresse et port (192.168.1.50:41234)")) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(code, { code = it.filter { c -> c.isDigit() }.take(6) }, label = { Text(tr("Code (6 chiffres)")) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Button(onClick = { bg { if (WatchInstaller.pair(ctx, pairAddr, code)) { paired = true; repair = false } } }, enabled = !busy && code.length == 6 && pairAddr.contains(':')) { Text(tr("Associer")) }
    } else Row {
        Text(tr("2. ✅ Montre associée"), fontSize = 12.5.sp, color = muted(), modifier = Modifier.weight(1f))
        TextButton(onClick = { repair = true }) { Text(tr("Réassocier"), fontSize = 12.sp) }
    }
    Spacer(Modifier.height(10.dp))
    Text(tr("3. L'adresse et le port de connexion sont en haut de l'écran « Débogage sans fil » de la montre. Laisse vide pour les chercher sur le Wi-Fi."), fontSize = 12.5.sp, color = muted())
    OutlinedTextField(addr, { addr = it }, label = { Text(tr("Adresse et port de connexion")) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(6.dp))
    Button(onClick = { bg { WatchInstaller.install(ctx, addr) } }, enabled = !busy && paired) {
        Text(if (ver == null) tr("Installer sur la montre") else tr("Mettre à jour la montre"))
    }
    status?.let { Spacer(Modifier.height(8.dp)); Text(it, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.primary) }
    Spacer(Modifier.height(10.dp))
    Text(tr("Ensuite, coupe le débogage sans fil de la montre (il use la batterie). Pour une mise à jour : réactive-le et touche « Mettre à jour la montre »."), fontSize = 12.sp, color = muted(.6f))
}

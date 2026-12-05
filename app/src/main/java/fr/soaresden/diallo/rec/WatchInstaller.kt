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
    fun lastHost(c: Context) = prefs(c).getString("host", "") ?: ""
    /** Début de l'adresse du Wi-Fi du téléphone (« 192.168.1. ») : la montre est sur le même réseau. */
    fun subnetPrefix(): String = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().firstNotNullOfOrNull { it.hostAddress }
            ?.substringBeforeLast('.')?.plus('.') ?: ""
    } catch (_: Throwable) { "" }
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
    // adresse IP commune (association et connexion), ports et code : rien que des chiffres à taper
    var ip by remember { mutableStateOf(WatchInstaller.lastHost(ctx).ifEmpty { WatchInstaller.subnetPrefix() }) }
    var pairPort by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(WatchInstaller.lastAddress(ctx).substringAfterLast(':', "")) }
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
        IpField(ip) { ip = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DigitsField(pairPort, tr("Port"), 5, Modifier.weight(1f)) { pairPort = it }
            DigitsField(code, tr("Code (6 chiffres)"), 6, Modifier.weight(1.3f)) { code = it }
        }
        Spacer(Modifier.height(6.dp))
        Button(onClick = { bg { if (WatchInstaller.pair(ctx, "$ip:$pairPort", code)) { paired = true; repair = false } } },
            enabled = !busy && code.length == 6 && pairPort.isNotEmpty() && ip.count { it == '.' } == 3) { Text(tr("Associer")) }
    } else Row {
        Text(tr("2. ✅ Montre associée"), fontSize = 12.5.sp, color = muted(), modifier = Modifier.weight(1f))
        TextButton(onClick = { repair = true }) { Text(tr("Réassocier"), fontSize = 12.sp) }
    }
    Spacer(Modifier.height(10.dp))
    Text(tr("3. Le port de connexion est en haut de l'écran « Débogage sans fil » de la montre, après les deux-points. Laisse vide pour chercher la montre sur le Wi-Fi."), fontSize = 12.5.sp, color = muted())
    if (paired && !repair) IpField(ip) { ip = it }
    DigitsField(port, tr("Port de connexion"), 5, Modifier.fillMaxWidth()) { port = it }
    Spacer(Modifier.height(6.dp))
    Button(onClick = { bg { WatchInstaller.install(ctx, if (port.isEmpty()) "" else "$ip:$port") } }, enabled = !busy && paired) {
        Text(if (ver == null) tr("Installer sur la montre") else tr("Mettre à jour la montre"))
    }
    status?.let { Spacer(Modifier.height(8.dp)); Text(it, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.primary) }
    Spacer(Modifier.height(10.dp))
    Text(tr("Ensuite, coupe le débogage sans fil de la montre (il use la batterie). Pour une mise à jour : réactive-le et touche « Mettre à jour la montre »."), fontSize = 12.sp, color = muted(.6f))
}

/** Adresse IP : clavier chiffres (la virgule devient un point). */
@Composable
private fun IpField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, { v -> onChange(v.replace(',', '.').filter { it.isDigit() || it == '.' }.take(15)) },
        label = { Text(tr("Adresse IP de la montre")) }, placeholder = { Text("192.168.1.50") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
}

@Composable
private fun DigitsField(value: String, label: String, max: Int, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, { v -> onChange(v.filter { it.isDigit() }.take(max)) }, label = { Text(label, maxLines = 1) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = modifier)
}

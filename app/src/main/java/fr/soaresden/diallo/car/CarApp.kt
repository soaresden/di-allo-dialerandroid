package fr.soaresden.diallo.car

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.telecom.TelecomManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.core.graphics.drawable.IconCompat
import fr.soaresden.diallo.CallRepository
import fr.soaresden.diallo.FavNumbers
import fr.soaresden.diallo.I18n
import fr.soaresden.diallo.R
import fr.soaresden.diallo.keyOf
import fr.soaresden.diallo.prettyNumber
import fr.soaresden.diallo.tr
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Di-Allô dans Android Auto (catégorie « appels », en bêta chez Google) :
 * clavier T9 qui filtre les contacts, favoris, récents, contacts par lettre.
 * Pendant l'appel, c'est l'écran d'appel d'Android Auto qui s'affiche.
 */
class DialloCarService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen {
            I18n.ensure(carContext)
            CarData.refresh(carContext)
            return HomeScreen(carContext)
        }
    }
}

/** Contacts et journal, chargés une fois par session (hors du fil principal). */
internal object CarData {
    @Volatile var data: CallRepository.Data? = null
    private val waiting = ArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var loading = false

    fun refresh(ctx: Context) {
        if (loading) return
        loading = true
        val app = ctx.applicationContext
        Thread {
            val d = try { CallRepository.load(app) } catch (_: Throwable) { null }
            main.post {
                data = d ?: data; loading = false
                val w = ArrayList(waiting); waiting.clear(); w.forEach { it() }
            }
        }.start()
    }

    /** Appelle [then] quand les données sont là (tout de suite si elles le sont déjà). */
    fun whenReady(then: () -> Unit) { if (data != null) then() else waiting.add(then) }

    val contacts: List<CallRepository.Contact> get() = data?.contacts ?: emptyList()
}

internal fun placeCall(ctx: CarContext, number: String) {
    if (number.isBlank()) return
    val tel = Uri.fromParts("tel", number, null)
    // voie officielle des applis de voiture : Android Auto lance l'appel et affiche son écran d'appel
    try { ctx.startCarApp(Intent(Intent.ACTION_CALL, tel)); return } catch (_: Throwable) { }
    try {
        if (ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED)
            ctx.getSystemService(TelecomManager::class.java).placeCall(tel, null)
    } catch (_: Throwable) {
        CarToast.makeText(ctx, tr("Impossible d'appeler"), CarToast.LENGTH_SHORT).show()
    }
}

private fun icon(ctx: Context, res: Int) = CarIcon.Builder(IconCompat.createWithResource(ctx, res)).build()

/** Touche dessinée : un cercle, le chiffre (ou la lettre) en grand, les lettres en petit. */
private val keyCache = HashMap<String, CarIcon>()
private fun keyIcon(big: String, small: String = ""): CarIcon = keyCache.getOrPut("$big|$small") {
    val s = 192
    val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = 0x66FFFFFF }
    c.drawCircle(s / 2f, s / 2f, s / 2f - 6, ring)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    p.textSize = if (small.isEmpty()) 96f else 84f
    val y = if (small.isEmpty()) s / 2f - (p.descent() + p.ascent()) / 2 else s * 0.56f
    c.drawText(big, s / 2f, y, p)
    if (small.isNotEmpty()) {
        p.textSize = 30f; p.typeface = Typeface.DEFAULT; p.color = 0xCCFFFFFF.toInt()
        c.drawText(small, s / 2f, s * 0.78f, p)
    }
    CarIcon.Builder(IconCompat.createWithBitmap(b)).build()
}

private fun limit(ctx: CarContext, type: Int, fallback: Int): Int = try {
    ctx.getCarService(ConstraintManager::class.java).getContentLimit(type)
} catch (_: Throwable) { fallback }

private fun contactRow(ctx: CarContext, c: CallRepository.Contact, sub: String? = null): Row =
    Row.Builder().setTitle(c.display)
        .addText(sub ?: listOfNotNull(c.label, prettyNumber(c.number)).joinToString(" · "))
        .setImage(icon(ctx, R.drawable.ic_car_call))
        .setOnClickListener { placeCall(ctx, c.number) }
        .build()

private fun loadingList(title: String): Template =
    ListTemplate.Builder().setTitle(title).setHeaderAction(Action.BACK).setLoading(true).build()

/* ---------------------------------------------------------------- Accueil */

internal class HomeScreen(ctx: CarContext) : Screen(ctx) {
    override fun onGetTemplate(): Template {
        fun nav(title: String, text: String, res: Int, open: () -> Screen) = Row.Builder().setTitle(title).addText(text)
            .setImage(icon(carContext, res)).setBrowsable(true).setOnClickListener { screenManager.push(open()) }.build()
        val list = ItemList.Builder()
            .addItem(nav(tr("Clavier T9"), tr("Tape les lettres du nom ou le numéro"), R.drawable.ic_car_dialpad) { T9Screen(carContext) })
            .addItem(nav(tr("Favoris"), tr("Un appui pour appeler"), R.drawable.ic_car_star) { FavoritesScreen(carContext) })
            .addItem(nav(tr("Récents"), tr("Derniers appels"), R.drawable.ic_car_history) { RecentsScreen(carContext) })
            .addItem(nav(tr("Contacts"), tr("Par lettre, de A à Z"), R.drawable.ic_car_person) { LettersScreen(carContext) })
            .build()
        return ListTemplate.Builder().setTitle("Di-Allô").setHeaderAction(Action.APP_ICON).setSingleList(list).build()
    }
}

/* ---------------------------------------------------------------- Clavier T9 */

private val KEYS = listOf("1" to "", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "0" to "+")

/** Même recherche que le clavier du téléphone : lettres du nom (T9) ou chiffres du numéro. */
internal fun t9Match(typed: String): List<CallRepository.Contact> {
    if (typed.isEmpty()) return emptyList()
    return CarData.contacts.asSequence()
        .filter { it.t9.contains(typed) || it.digits.contains(typed) }
        .map { c -> Triple(c, if (c.t9.split(' ').any { w -> w.startsWith(typed) } || c.digits.startsWith(typed)) 0 else 1, c.display.lowercase()) }
        .sortedWith(compareBy<Triple<CallRepository.Contact, Int, String>> { it.second }.thenByDescending { it.first.calls }.thenBy { it.third })
        .map { it.first }.distinctBy { keyOf(it.number) }.toList()
}

/**
 * Grille de touches. Le titre ne change jamais (Android Auto compte un changement de titre comme un nouvel écran) :
 * ce qui est tapé s'affiche sur la touche « effacer », et la touche « résultats » donne le nombre de contacts.
 */
internal class T9Screen(ctx: CarContext) : Screen(ctx) {
    private var typed = ""
    init { CarData.whenReady { invalidate() } }

    override fun onGetTemplate(): Template {
        if (CarData.data == null) return GridTemplate.Builder().setTitle(tr("Clavier T9")).setHeaderAction(Action.BACK).setLoading(true).build()
        val n = t9Match(typed).size
        val items = ItemList.Builder()
        KEYS.forEach { (d, letters) ->
            items.addItem(GridItem.Builder().setTitle(d).setText(letters.ifEmpty { " " }).setImage(keyIcon(d, letters))
                .setOnClickListener { if (typed.length < 20) { typed += d; invalidate() } }.build())
        }
        items.addItem(GridItem.Builder().setTitle(if (typed.isEmpty()) tr("Effacer") else typed).setText(tr("Effacer"))
            .setImage(icon(carContext, R.drawable.ic_car_backspace))
            .setOnClickListener { if (typed.isNotEmpty()) { typed = typed.dropLast(1); invalidate() } }.build())
        items.addItem(GridItem.Builder().setTitle(if (typed.isEmpty()) tr("Résultats") else trn(n)).setText(tr("Voir la liste"))
            .setImage(icon(carContext, R.drawable.ic_car_person))
            .setOnClickListener { if (typed.isNotEmpty()) screenManager.push(T9ResultsScreen(carContext, typed)) }.build())
        return GridTemplate.Builder().setTitle(tr("Clavier T9")).setHeaderAction(Action.BACK).setSingleList(items.build())
            .setActionStrip(ActionStrip.Builder().addAction(Action.Builder().setTitle(tr("Tout effacer")).setOnClickListener { typed = ""; invalidate() }.build()).build())
            .build()
    }

    private fun trn(n: Int) = fr.soaresden.diallo.trn(n, "{0} contact", "{0} contacts")
}

internal class T9ResultsScreen(ctx: CarContext, private val typed: String) : Screen(ctx) {
    override fun onGetTemplate(): Template {
        val max = limit(carContext, ConstraintManager.CONTENT_LIMIT_TYPE_LIST, 6)
        val list = ItemList.Builder()
        var room = max
        // un numéro tapé en entier : on peut l'appeler tel quel
        if (typed.length >= 3) {
            list.addItem(Row.Builder().setTitle(tr("Appeler {0}", prettyNumber(typed))).setImage(icon(carContext, R.drawable.ic_car_call))
                .setOnClickListener { placeCall(carContext, typed) }.build()); room--
        }
        val found = t9Match(typed)
        found.take(room.coerceAtLeast(0)).forEach { list.addItem(contactRow(carContext, it)) }
        if (found.isEmpty() && typed.length < 3) list.setNoItemsMessage(tr("Aucun contact ne correspond"))
        return ListTemplate.Builder().setTitle(typed).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

/* ---------------------------------------------------------------- Favoris, récents */

internal class FavoritesScreen(ctx: CarContext) : Screen(ctx) {
    init { CarData.whenReady { invalidate() } }
    override fun onGetTemplate(): Template {
        if (CarData.data == null) return loadingList(tr("Favoris"))
        val fs = FavNumbers.snap(carContext)
        val favs = CarData.contacts.filter { fs.isFav(it.number, it.starred || it.groups.contains("⭐ Favoris")) }
            .distinctBy { keyOf(it.number) }.sortedWith(compareByDescending<CallRepository.Contact> { it.calls }.thenBy { it.display.lowercase() })
        val list = ItemList.Builder()
        favs.take(limit(carContext, ConstraintManager.CONTENT_LIMIT_TYPE_LIST, 6)).forEach { list.addItem(contactRow(carContext, it)) }
        if (favs.isEmpty()) list.setNoItemsMessage(tr("Aucun favori : ajoute-les avec l'étoile dans Di-Allô"))
        return ListTemplate.Builder().setTitle(tr("Favoris")).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

internal class RecentsScreen(ctx: CarContext) : Screen(ctx) {
    init { CarData.whenReady { invalidate() } }
    override fun onGetTemplate(): Template {
        val d = CarData.data ?: return loadingList(tr("Récents"))
        val fmt = SimpleDateFormat("EEE HH:mm", I18n.locale)
        val list = ItemList.Builder()
        // un appel par numéro, le plus récent d'abord
        d.calls.distinctBy { keyOf(it.number) }.take(limit(carContext, ConstraintManager.CONTENT_LIMIT_TYPE_LIST, 6)).forEach { e ->
            val kind = when (e.type) {
                CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> tr("↙ manqué")
                CallLog.Calls.OUTGOING_TYPE -> tr("↗ sortant")
                else -> tr("↙ reçu")
            }
            list.addItem(Row.Builder().setTitle(e.name ?: prettyNumber(e.number)).addText("$kind · " + fmt.format(Date(e.date)))
                .setImage(icon(carContext, R.drawable.ic_car_call)).setOnClickListener { placeCall(carContext, e.number) }.build())
        }
        return ListTemplate.Builder().setTitle(tr("Récents")).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

/* ---------------------------------------------------------------- Contacts par lettre */

internal fun initialOf(c: CallRepository.Contact): Char {
    val ch = Normalizer.normalize(c.display, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").uppercase().firstOrNull() ?: '#'
    return if (ch in 'A'..'Z') ch else '#'
}

/** Toutes les lettres d'un coup : on arrive directement à « M » sans faire défiler toute la liste. */
internal class LettersScreen(ctx: CarContext) : Screen(ctx) {
    init { CarData.whenReady { invalidate() } }
    override fun onGetTemplate(): Template {
        if (CarData.data == null) return GridTemplate.Builder().setTitle(tr("Contacts")).setHeaderAction(Action.BACK).setLoading(true).build()
        val byLetter = CarData.contacts.distinctBy { keyOf(it.number) }.groupBy { initialOf(it) }
        val letters = byLetter.keys.sorted().let { l -> l.filter { it != '#' } + l.filter { it == '#' } }
        val max = limit(carContext, ConstraintManager.CONTENT_LIMIT_TYPE_GRID, 12)
        val items = ItemList.Builder()
        if (letters.size <= max) letters.forEach { ch ->
            items.addItem(GridItem.Builder().setTitle(ch.toString()).setText("${byLetter[ch]?.size ?: 0}").setImage(keyIcon(ch.toString()))
                .setOnClickListener { screenManager.push(LetterScreen(carContext, setOf(ch), ch.toString())) }.build())
        } else KEYS.drop(1).dropLast(1).forEach { (d, group) ->
            // écran trop petit pour 26 lettres : groupes du clavier (ABC, DEF…)
            val set = group.toSet()
            items.addItem(GridItem.Builder().setTitle(group).setText(d).setImage(keyIcon(group.take(1), group))
                .setOnClickListener { screenManager.push(LetterScreen(carContext, set, group)) }.build())
        }
        return GridTemplate.Builder().setTitle(tr("Contacts")).setHeaderAction(Action.BACK).setSingleList(items.build()).build()
    }
}

internal class LetterScreen(ctx: CarContext, private val letters: Set<Char>, private val title: String) : Screen(ctx) {
    override fun onGetTemplate(): Template {
        val all = CarData.contacts.distinctBy { keyOf(it.number) }.filter { initialOf(it) in letters }.sortedBy { it.display.lowercase() }
        val list = ItemList.Builder()
        all.take(limit(carContext, ConstraintManager.CONTENT_LIMIT_TYPE_LIST, 6)).forEach { list.addItem(contactRow(carContext, it)) }
        if (all.isEmpty()) list.setNoItemsMessage(tr("Aucun contact"))
        return ListTemplate.Builder().setTitle(title).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

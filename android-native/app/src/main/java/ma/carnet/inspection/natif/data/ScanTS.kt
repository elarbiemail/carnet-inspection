package ma.carnet.inspection.natif.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.javascript.Function
import org.mozilla.javascript.ScriptableObject
import java.io.File
import java.util.UUID

/**
 * Lecture des tableaux de service scannés : l'image est lue par le moteur de vision de l'assistant IA, puis
 * assets/scan-service.js (commun au web, au Mac et à iNSPECTAPP) nettoie, recoupe et signale les doutes.
 */
object ScanTS {
    private var scope: ScriptableObject? = null
    private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }

    @Synchronized
    fun call(q: JSONObject): JSONObject {
        val cx = org.mozilla.javascript.Context.enter()
        try {
            cx.optimizationLevel = -1
            val s = scope ?: cx.initSafeStandardObjects().also { sc ->
                val src = app!!.assets.open("scan-service.js").use { String(it.readBytes(), Charsets.UTF_8) }
                cx.evaluateString(sc, src, "scan-service.js", 1, null)
                cx.evaluateString(sc, "function __json(t){ return ScanTS.json(t); }", "pont", 1, null)
                scope = sc
            }
            return JSONObject(org.mozilla.javascript.Context.toString((s.get("__json", s) as Function).call(cx, s, s, arrayOf<Any>(q.toString()))))
        } finally { org.mozilla.javascript.Context.exit() }
    }
    /** Place de chaque séance sur la grille de la semaine. */
    fun modele(l: List<JSONObject>): JSONObject? = try { call(JSONObject().put("op", "modele").put("horaire", JSONArray(l))) } catch (_: Throwable) { null }

    class Page(val id: String, val file: File, val source: String, val ensId: String = "", var deja: Boolean = false) {
        var fiche: JSONObject? = null; var quiId = ""; var quiSur = false
    }
    class Dossier(var ensId: String, var ensSur: Boolean, val page: Int?, val pages: List<Int>, val fiche: JSONObject?) {
        val lignes = (fiche?.arr("horaire") ?: emptyList()).map { JSONObject(it.toString()).also { l -> if (l.s("classe") == "Classe ?") l.put("classe", "") } }.toMutableList()
        val alertes = (0 until (fiche?.optJSONArray("alertes")?.length() ?: 0)).map { fiche!!.optJSONArray("alertes")!!.optString(it) }.toMutableList()
        val recoupe = fiche?.optBoolean("recoupe") ?: false
        var ok = false; var verdict: JSONObject? = null
    }

    fun dir(ctx: Context) = File(ctx.cacheDir, "scan").also { it.mkdirs() }
    fun save(ctx: Context, b: Bitmap): File = File(dir(ctx), UUID.randomUUID().toString() + ".jpg").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) } }
    fun load(f: File, max: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        var n = 1; while (maxOf(o.outWidth, o.outHeight) / (n * 2) >= max) n *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = n })
    }
    fun tourner(f: File, deg: Int) {
        val b = BitmapFactory.decodeFile(f.path) ?: return
        val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
        f.outputStream().use { r.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    }
    /** Pages d'un PDF ou photo (réduite à 2 400 px). */
    fun ouvrir(ctx: Context, f: File, nom: String, ensId: String = "", deja: Boolean = false): List<Page> {
        val tete = f.inputStream().use { val b = ByteArray(4); it.read(b); String(b, Charsets.ISO_8859_1) }
        if (tete == "%PDF") {
            val out = mutableListOf<Page>()
            ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd -> PdfRenderer(pfd).use { r ->
                for (i in 0 until minOf(r.pageCount, 60)) r.openPage(i).use { p ->
                    val k = 2300f / maxOf(p.width, p.height); val b = Bitmap.createBitmap((p.width * k).toInt(), (p.height * k).toInt(), Bitmap.Config.ARGB_8888)
                    b.eraseColor(android.graphics.Color.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    out.add(Page(UUID.randomUUID().toString(), save(ctx, b), nom, ensId, deja)); b.recycle()
                }
            } }
            return out
        }
        val b = ma.carnet.inspection.natif.ui.decode(f, 1600) ?: return emptyList()
        val k = 2400f / maxOf(b.width, b.height)
        val c = if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true) else b
        return listOf(Page(UUID.randomUUID().toString(), save(ctx, c), nom, ensId, deja))
    }
    fun ouvrirUri(ctx: Context, u: Uri): List<Page> {
        val t = File(dir(ctx), "entree-" + UUID.randomUUID()); ctx.contentResolver.openInputStream(u)?.use { i -> t.outputStream().use { i.copyTo(it) } } ?: return emptyList()
        return try { ouvrir(ctx, t, Attach.nameOf(ctx, u)) } finally { t.delete() }
    }

    fun ens(): JSONArray = JSONArray(Store.list("enseignants").map { JSONObject().put("id", it.s("id")).put("nom", it.s("nom")).put("nomFr", it.s("nomFr")).put("nomAr", it.s("nomAr")).put("ppr", it.s("ppr")).put("etablissementId", it.s("etablissementId")) })
    fun cycle(ensId: String, etabId: String): String {
        val e = Store.byId("enseignants", ensId); val c = Store.byId("etablissements", e?.s("etablissementId")?.ifEmpty { null } ?: etabId)?.s("cycle") ?: ""
        return if (c == "college" || c == "qualifiant") c else e?.s("cycleEns")?.takeIf { it == "college" || it == "qualifiant" } ?: ""
    }
    /** Lit une page ; si elle est de travers, elle est tournée puis relue une fois. */
    suspend fun lire(ctx: Context, p: Page, ensId: String, etabId: String, liste: JSONArray) {
        val opts = JSONObject().put("cycle", cycle(p.ensId.ifEmpty { ensId }, etabId)); val prompt = call(JSONObject().put("op", "prompt")).s("prompt")
        var f = JSONObject()
        for (tour in 0..1) {
            val t = Ai.vision(ctx, prompt, p.file.readBytes())
            f = call(JSONObject().put("op", "lire").put("texte", t).put("opts", opts)).optJSONArray("fiches")?.optJSONObject(0) ?: call(JSONObject().put("op", "fiche").put("fiche", JSONObject())).getJSONObject("fiche")
            val r = f.optInt("rotation"); if (r == 0 || tour == 1) break
            tourner(p.file, r)
        }
        p.fiche = f
        if (p.ensId.isNotEmpty()) { p.quiId = p.ensId; p.quiSur = true; return }
        val c = JSONObject().put("etablissementId", etabId)
        val q = call(JSONObject().put("op", "rapprocher").put("fiche", f).put("ens", liste).put("ctx", c)).optJSONObject("ens")
            ?: call(JSONObject().put("op", "reconnaitre").put("textes", JSONArray(listOf(f.s("nom"), f.s("nomAr"), f.s("ppr"), p.source.substringBeforeLast('.')))).put("ens", liste).put("ctx", c)).optJSONObject("ens")
        p.quiId = q?.s("id") ?: ""; p.quiSur = q?.optBoolean("sur") ?: false
    }
    fun assembler(pages: List<Page>, ensId: String): List<Dossier> {
        val a = JSONArray(pages.map { JSONObject().put("grille", it.fiche?.arr("horaire")?.isNotEmpty() ?: false).put("id", it.quiId.ifEmpty { it.ensId }).put("sur", it.quiSur).put("source", it.source) })
        return call(JSONObject().put("op", "assembler").put("pages", a)).arr("dossiers").map { d ->
            val pi = d.optInt("page"); val l = d.optJSONArray("pages")!!; val lu = d.s("id")
            Dossier(ensId.ifEmpty { lu }, ensId.isNotEmpty() || d.optBoolean("sur"), pi, (0 until l.length()).map { l.getInt(it) }, pages[pi].fiche).also { x ->
                if (ensId.isNotEmpty() && lu.isNotEmpty() && lu != ensId && d.optBoolean("sur")) x.alertes.add(0, "Cette feuille semble être celle de " + (Store.byId("enseignants", lu)?.s("nom") ?: "une autre personne") + ".")
                if (x.fiche != null && x.lignes.isEmpty()) x.alertes.add("Aucun emploi du temps lu sur cette page.")
            }
        }
    }
    fun importer(txt: String, ensId: String, etabId: String): List<Dossier> =
        call(JSONObject().put("op", "lire").put("texte", txt).put("opts", JSONObject().put("cycle", cycle(ensId, etabId)))).arr("fiches").filter { it.arr("horaire").isNotEmpty() }.map { f ->
            val q = call(JSONObject().put("op", "rapprocher").put("fiche", f).put("ens", ens()).put("ctx", JSONObject().put("etablissementId", etabId))).optJSONObject("ens")
            Dossier(ensId.ifEmpty { q?.s("id") ?: "" }, ensId.isNotEmpty() || q?.optBoolean("sur") == true, null, emptyList(), f)
        }
    /** Enregistre l'emploi du temps relu, joint les pages, contrôle le tableau (et la feuille de la tâche). */
    fun enregistrer(ctx: Context, d: Dossier, pages: List<Page>, taskId: String, joindre: Boolean) {
        val e0 = Store.byId("enseignants", d.ensId) ?: return
        val h = call(JSONObject().put("op", "enregistrer").put("horaire", JSONArray(d.lignes)).put("matiere", e0.s("matiere"))).optJSONArray("horaire") ?: JSONArray()
        Store.upsert("enseignants", JSONObject(e0.toString()).put("horaire", h))
        val neuves = d.pages.mapNotNull { pages.getOrNull(it) }.filter { !it.deja }
        if (joindre && !d.ok && neuves.isNotEmpty()) {
            val base = listOf(e0.s("ppr"), e0.s("nom")).filter { it.isNotEmpty() }.joinToString("_").replace(Regex("[^\\p{L}\\d]+"), "_") + "_feuille_personnelle"
            val uris = neuves.mapIndexed { i, p -> val n = File(dir(ctx), base + (if (neuves.size > 1) "_${i + 1}" else "") + ".jpg"); p.file.copyTo(n, true); p.deja = true; FileOps.uri(ctx, n) }
            Attach.add(ctx, "enseignants", d.ensId, uris, "feuille_personnelle")
        }
        val neuf = JSONObject().put("enseignantId", d.ensId).put("nom", e0.s("nom")).put("ppr", e0.s("ppr")).put("statut", "en_attente").put("observation", "")
        val t = if (taskId.isEmpty()) null else Store.byId("tasks", taskId)?.let { JSONObject(it.toString()) }
        if (t != null) {
            val a = t.optJSONArray("feuilles") ?: JSONArray().also { t.put("feuilles", it) }
            var i = (0 until a.length()).firstOrNull { a.optJSONObject(it)?.s("enseignantId") == d.ensId } ?: -1
            val r = ControleTS.controler(t, if (i >= 0) a.getJSONObject(i) else neuf); if (i < 0) { i = a.length() }; a.put(i, r)
            Store.upsert("tasks", t); d.verdict = r
        } else d.verdict = ControleTS.controler(JSONObject(), neuf)
        d.ok = true
    }
    fun json(d: Dossier): String {
        val e = Store.byId("enseignants", d.ensId) ?: JSONObject()
        return JSONObject().put("nom", e.s("nom")).put("nomAr", e.s("nomAr")).put("ppr", e.s("ppr")).put("matiere", e.s("matiere")).put("recap", d.fiche?.optJSONArray("recap") ?: JSONArray())
            .put("totalHeures", d.fiche?.optDouble("total") ?: 0.0).put("horaire", JSONArray(d.lignes)).toString(2)
    }
}

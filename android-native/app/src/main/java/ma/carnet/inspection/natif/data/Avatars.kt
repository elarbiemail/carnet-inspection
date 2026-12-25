package ma.carnet.inspection.natif.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Avatars illustrés des enseignant(e)s, partagés avec les carnets Mac et web (champ avatarAssetId, image sur Drive).
 * Ordre d'affichage : photo du téléphone, photo du carnet web (photoAssetId), avatar illustré, initiales.
 * Seuls le genre et la tranche d'âge partent au moteur d'images, jamais le nom.
 */
object Avatars {
    private const val LOCAL = "local"
    private const val REMOVED = "removed"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    /** Avancement affiché dans Réglages ; vide si aucune série n'est en cours. */
    val status = androidx.compose.runtime.mutableStateOf("")
    val running = androidx.compose.runtime.mutableStateOf(false)

    private fun dir(ctx: Context) = File(ctx.filesDir, "avatars").also { it.mkdirs() }
    private fun img(ctx: Context, id: String) = File(dir(ctx), "$id-ia.jpg")
    private fun mark(ctx: Context, id: String) = File(dir(ctx), "$id-ia.id")
    private fun state(ctx: Context, id: String) = mark(ctx, id).let { if (it.exists()) it.readText() else "" }
    fun has(ctx: Context, id: String) = id.isNotEmpty() && img(ctx, id).exists()
    fun load(ctx: Context, id: String): Bitmap? = if (has(ctx, id)) BitmapFactory.decodeFile(img(ctx, id).path) else null
    fun missing(ctx: Context) = Store.list("enseignants").filter {
        !Photos.has(ctx, it.s("id")) && !has(ctx, it.s("id")) && it.s("photoAssetId").isEmpty() && it.s("avatarAssetId").isEmpty()
    }

    fun remove(ctx: Context, id: String) { img(ctx, id).delete(); mark(ctx, id).writeText(REMOVED); Store.version.intValue++ }

    private fun seed(id: String): Int { var h = 7L; id.forEach { h = (h * 31 + it.code) % 1000003 }; return h.toInt() }
    private fun age(e: JSONObject): String {
        val y = java.time.LocalDate.now().year
        val n = e.s("anneeNaissance").ifEmpty { e.s("dateNaissance") }.take(4).toIntOrNull()
        val r = e.s("dateRecrutement").take(4).toIntOrNull()
        val a = when {
            n != null && n in 1941 until y - 18 -> y - n
            r != null && r > 1970 -> y - r + 24
            e.s("statut") == "stagiaire" -> 25
            else -> 38
        }
        return when { a < 32 -> "in their late twenties"; a < 45 -> "in their late thirties"; a < 56 -> "in their late forties"; else -> "in their late fifties, with some grey hair" }
    }
    private fun prompt(e: JSONObject): String {
        val who = when (e.s("genre")) { "F" -> "woman"; "H" -> "man"; else -> "person" }
        val bg = listOf("pale sage green", "light sky blue", "soft peach", "light lavender", "warm sand")[seed(e.s("id")) % 5]
        return "Friendly avatar portrait of a Moroccan $who teacher ${age(e)}, head and shoulders, facing the viewer, gentle smile, professional casual clothing, " +
            "soft watercolor illustration, plain $bg background, centered, no text, no logo, illustration only, not photorealistic."
    }

    /** Crée l'avatar d'une fiche (Pollinations : gratuit, sans clé). */
    suspend fun generate(ctx: Context, e: JSONObject) {
        val id = e.s("id"); val again = has(ctx, id)
        withContext(Dispatchers.IO) {
            val sd = seed(id) + if (again) (System.currentTimeMillis() % 9973).toInt() else 0
            val c = URL("https://image.pollinations.ai/prompt/" + URLEncoder.encode(prompt(e), "UTF-8").replace("+", "%20") +
                "?width=512&height=512&nologo=true&safe=true&seed=$sd").openConnection() as HttpURLConnection
            c.connectTimeout = 20000; c.readTimeout = 90000
            try {
                val code = c.responseCode
                if (code != 200) throw Exception(if (code == 429) "service occupé (429), réessayez dans une minute" else "service indisponible ($code)")
                val data = c.inputStream.use { it.readBytes() }
                val b = BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw Exception("image illisible")
                val n = minOf(b.width, b.height)
                val sq = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, (b.width - n) / 2, (b.height - n) / 2, n, n), 240, 240, true)
                img(ctx, id).outputStream().use { sq.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                mark(ctx, id).writeText(LOCAL)
            } finally { c.disconnect() }
        }
        Store.version.intValue++
    }

    /** Toutes les fiches sans photo ni avatar. Un échec n'arrête pas la série : nouvelle tentative, puis fiche suivante. */
    fun runBatch(context: Context) {
        if (running.value) { job?.cancel(); return }
        val ctx = context.applicationContext
        val l = missing(ctx)
        if (l.isEmpty()) { status.value = "Chaque enseignant(e) a déjà une photo ou un avatar."; return }
        running.value = true
        job = scope.launch {
            var ok = 0; var row = 0; var err = ""
            try {
                for ((i, e) in l.withIndex()) {
                    status.value = "Création des avatars : $i / ${l.size}…"
                    var done = false
                    for (attempt in 0..1) {
                        try { generate(ctx, e); done = true; break }
                        catch (x: kotlinx.coroutines.CancellationException) { throw x }
                        catch (x: Exception) { err = x.message ?: "erreur réseau"; if (attempt == 0) delay(6000) }
                    }
                    if (done) { ok++; row = 0 } else if (++row >= 4) break
                    delay(1500)
                }
            } finally {
                running.value = false
                status.value = "$ok avatar(s) créé(s) sur ${l.size}." + (if (ok < l.size && err.isNotEmpty()) " Dernier problème : $err." else "") + (if (ok > 0) " Synchronisez pour les partager." else "")
            }
        }
    }

    /** Avant l'envoi de la sauvegarde : dépose les nouveaux avatars sur Drive et note leur référence dans la fiche. */
    suspend fun push(ctx: Context, tk: String) {
        val l = withContext(Dispatchers.Main) { Store.list("enseignants").map { it.s("id") } }
        var folder = ""
        for (id in l) {
            val st = state(ctx, id)
            if (st != LOCAL && st != REMOVED) continue
            var aid = ""; var entry: JSONObject? = null
            if (st == LOCAL) {
                val f = img(ctx, id); if (!f.exists()) { mark(ctx, id).delete(); continue }
                if (folder.isEmpty()) folder = DriveSync.subFolder(tk, "Photos")
                val name = "avatar-$id.jpg"
                val fid = DriveSync.uploadBytes(tk, folder, name, "image/jpeg", f.readBytes())
                aid = "ast_" + java.util.UUID.randomUUID().toString().replace("-", "").take(16)
                entry = JSONObject().put("driveFileId", fid).put("type", "image/jpeg").put("name", name)
            }
            withContext(Dispatchers.Main) {
                val e = Store.byId("enseignants", id) ?: return@withContext
                entry?.let { x -> (Store.root.optJSONObject("assetsIndex") ?: JSONObject().also { Store.root.put("assetsIndex", it) }).put(aid, x) }
                Store.upsert("enseignants", JSONObject(e.toString()).put("avatarAssetId", aid))
            }
            if (aid.isEmpty()) mark(ctx, id).delete() else mark(ctx, id).writeText(aid)
        }
    }

    /** Après la synchronisation : récupère les photos et avatars ajoutés sur le Mac ou dans le carnet web. */
    suspend fun fetch(ctx: Context, tk: String) {
        val (l, idx) = withContext(Dispatchers.Main) {
            Store.list("enseignants").map { it.s("id") to it.s("photoAssetId").ifEmpty { it.s("avatarAssetId") } } to
                JSONObject((Store.root.optJSONObject("assetsIndex") ?: JSONObject()).toString())
        }
        var n = 0
        for ((id, aid) in l) {
            val st = state(ctx, id)
            if (st == LOCAL || st == REMOVED) continue
            if (aid.isEmpty()) { if (st.isNotEmpty()) { img(ctx, id).delete(); mark(ctx, id).delete(); n++ }; continue }
            if (st == aid && has(ctx, id)) continue
            val fid = idx.optJSONObject(aid)?.s("driveFileId") ?: ""
            if (fid.isEmpty()) continue
            try {
                val data = DriveSync.download(tk, fid)
                val b = BitmapFactory.decodeByteArray(data, 0, data.size) ?: continue
                val m = minOf(b.width, b.height)
                val sq = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, (b.width - m) / 2, (b.height - m) / 2, m, m), 320, 320, true)
                img(ctx, id).outputStream().use { sq.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                mark(ctx, id).writeText(aid); n++
            } catch (_: Exception) {}
        }
        if (n > 0) withContext(Dispatchers.Main) { Store.version.intValue++ }
    }
}

package ma.carnet.inspection.natif.data

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Brouillons de documents partagés avec le carnet web et Mac : { id, kind:"doc", taskId, docType, isNew, doc,
 * updatedAt, device, deviceId }. Ils ont leur propre fichier et voyagent dans sauvegarde-donnees.json
 * (« drafts » et « tombstones.drafts ») : le plus récent l'emporte, une suppression plus récente aussi.
 */
object SharedDrafts {
    private var file: File? = null
    private var ctx: Context? = null
    private var deviceId = "android"
    private var items: List<JSONObject> = emptyList()
    private var tomb: MutableMap<String, String> = mutableMapOf()
    /** Document ouvert dans l'éditeur : son brouillon n'est jamais remplacé par une fusion. */
    @Volatile var editingId: String? = null
    val version = mutableIntStateOf(0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pushJob: Job? = null

    fun init(c: Context) {
        ctx = c.applicationContext
        val p = c.getSharedPreferences("carnet", Context.MODE_PRIVATE)
        deviceId = p.getString("draftDeviceId", null) ?: ("and-" + UUID.randomUUID().toString().take(8)).also { p.edit().putString("draftDeviceId", it).apply() }
        val f = File(c.filesDir, "brouillons.json"); file = f
        try {
            if (f.exists()) { val r = JSONObject(f.readText()); items = r.arr("drafts").filter { it.s("id").isNotEmpty() }; tomb = mapOfTomb(r.optJSONObject("tombstones")) }
        } catch (_: Exception) {}
    }

    private fun mapOfTomb(o: JSONObject?): MutableMap<String, String> { val m = mutableMapOf<String, String>(); o?.keys()?.forEach { m[it] = o.optString(it) }; return m }
    private fun ms(iso: String): Long = try { Instant.parse(iso).toEpochMilli() } catch (_: Exception) { 0L }

    @Synchronized private fun persist() {
        val r = JSONObject().put("drafts", JSONArray(items)).put("tombstones", JSONObject(tomb.toMap()))
        try {
            val f = file ?: return; val tmp = File(f.parentFile, f.name + ".tmp"); tmp.writeText(r.toString())
            if (!tmp.renameTo(f)) f.writeText(r.toString())
        } catch (_: Exception) {}
        version.intValue++
    }

    fun list(): List<JSONObject> = items.sortedByDescending { ms(it.s("updatedAt")) }
    fun find(id: String): JSONObject? = items.firstOrNull { it.s("id") == id }
    /** Brouillon d'un nouveau document du même type, déjà commencé pour cette tâche. */
    fun findNew(taskId: String, type: String, tplId: String?): JSONObject? = list().firstOrNull {
        it.optBoolean("isNew") && it.s("taskId") == taskId && it.s("docType") == type && Store.byId("documents", it.s("id")) == null &&
            (type != "custom" || it.optJSONObject("doc")?.s("templateId") == (tplId ?: "")) }
    fun newer(draft: JSONObject, saved: JSONObject): Boolean = ms(draft.s("updatedAt")) > ms(saved.s("updatedAt"))

    /** Même contenu, sans tenir compte des dates de mise à jour ni des champs vides. */
    fun same(a: JSONObject, b: JSONObject): Boolean = canon(a, true) == canon(b, true)
    private fun canon(v: Any?, top: Boolean = false): Any? = when (v) {
        null, JSONObject.NULL, "" -> null
        is JSONObject -> v.keys().asSequence().filter { !(top && (it == "updatedAt" || it == "createdAt")) }.mapNotNull { k -> canon(v.opt(k))?.let { k to it } }.toMap()
        is JSONArray -> (0 until v.length()).map { canon(v.opt(it)) }
        is Number -> v.toDouble()
        else -> v
    }

    /** Enregistre le brouillon ; renvoie vrai si le document diffère de la version enregistrée (ou du modèle de départ). */
    fun edit(doc: JSONObject, saved: JSONObject?, baseline: JSONObject?): Boolean {
        val id = doc.s("id"); if (id.isEmpty()) return false
        val refDoc = saved ?: baseline
        if (refDoc != null && same(doc, refDoc)) { discard(id); return false }
        if (find(id)?.optJSONObject("doc")?.let { same(it, doc) } == true) return true
        val rec = JSONObject().put("id", id).put("kind", "doc").put("taskId", doc.s("taskId")).put("docType", doc.s("type")).put("isNew", saved == null)
            .put("doc", JSONObject(doc.toString())).put("updatedAt", Store.now()).put("device", "Android").put("deviceId", deviceId)
        items = items.filter { it.s("id") != id } + rec
        persist(); schedulePush()
        return true
    }

    fun discard(id: String) {
        if (find(id) == null) return
        items = items.filter { it.s("id") != id }; tomb[id] = Store.now()
        persist(); schedulePush()
    }

    /** Fusionne les brouillons d'une sauvegarde reçue ; renvoie le nombre de brouillons venus d'un autre appareil. */
    fun mergeRemote(remote: JSONObject): Int {
        mapOfTomb(remote.optJSONObject("tombstones")?.optJSONObject("drafts")).forEach { (k, v) -> if (ms(v) > ms(tomb[k] ?: "")) tomb[k] = v }
        val limit = Instant.now().minus(Duration.ofDays(90)).toEpochMilli()
        tomb = tomb.filterValues { ms(it) >= limit }.toMutableMap()
        val byId = LinkedHashMap<String, JSONObject>(); items.forEach { byId[it.s("id")] = it }
        var received = 0
        remote.arr("drafts").forEach { r ->
            val id = r.s("id")
            if (id.isEmpty() || r.optJSONObject("doc") == null || id == editingId) return@forEach
            if (tomb[id]?.let { ms(it) >= ms(r.s("updatedAt")) } == true) return@forEach
            val l = byId[id]
            if (l == null || ms(r.s("updatedAt")) > ms(l.s("updatedAt"))) { byId[id] = r; if (r.s("deviceId") != deviceId) received++ }
        }
        items = byId.values.filter { d ->
            val id = d.s("id"); val sv = Store.byId("documents", id)
            id == editingId || (tomb[id]?.let { ms(it) >= ms(d.s("updatedAt")) } != true && !(sv != null && ms(sv.s("updatedAt")) > 0 && ms(sv.s("updatedAt")) >= ms(d.s("updatedAt"))))
        }
        persist()
        return received
    }

    fun exportInto(copy: JSONObject) {
        copy.put("drafts", JSONArray(items))
        val tb = copy.optJSONObject("tombstones") ?: JSONObject().also { copy.put("tombstones", it) }
        tb.put("drafts", JSONObject(tomb.toMap()))
    }

    /** Envoi discret sur Drive, environ 15 s après la dernière modification (seulement si la connexion Google est encore valable). */
    private fun schedulePush() {
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(15_000)
            val c = ctx ?: return@launch
            launch(kotlinx.coroutines.NonCancellable) { try { DriveSync.pushDrafts(c) } catch (_: Throwable) {} }
        }
    }

    fun label(r: JSONObject): String = r.optJSONObject("doc")?.let { Docs.label(it) } ?: Docs.LABELS[r.s("docType")] ?: "Document"
    fun ago(iso: String): String {
        val m = (System.currentTimeMillis() - ms(iso)) / 60000
        return when { m < 1 -> "à l'instant"; m < 60 -> "il y a $m min"; m < 1440 -> "il y a ${m / 60} h"; else -> "le " + fmtDate(iso) }
    }
}

package ma.carnet.inspection.natif.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.javascript.Function
import org.mozilla.javascript.ScriptableObject

/**
 * Contrôle automatique des tableaux de service selon le guide de juillet 2021. Les règles sont dans
 * assets/controle-service.js, le même fichier que le carnet web, le Mac et iNSPECTAPP.
 */
object ControleTS {
    private var scope: ScriptableObject? = null
    private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }

    @Synchronized
    private fun call(q: JSONObject): String {
        val cx = org.mozilla.javascript.Context.enter()
        try {
            cx.optimizationLevel = -1   // pas de compilation en bytecode : obligatoire sur Android
            val s = scope ?: cx.initSafeStandardObjects().also { sc ->
                val src = app!!.assets.open("controle-service.js").use { String(it.readBytes(), Charsets.UTF_8) }
                cx.evaluateString(sc, src, "controle-service.js", 1, null)
                cx.evaluateString(sc, "function __json(t){ return ControleTS.json(t); }", "pont", 1, null)
                scope = sc
            }
            return org.mozilla.javascript.Context.toString((s.get("__json", s) as Function).call(cx, s, s, arrayOf<Any>(q.toString())))
        } finally { org.mozilla.javascript.Context.exit() }
    }

    private fun etabOf(id: String) = Store.byId("etablissements", id)
    /** Contrôle une feuille : validée si le tableau est conforme, sinon en attente avec ses motifs. */
    fun controler(t: JSONObject, f: JSONObject): JSONObject {
        val e = Store.byId("enseignants", f.s("enseignantId")) ?: JSONObject().put("nom", f.s("nom")).put("ppr", f.s("ppr"))
        val et = etabOf(e.s("etablissementId").ifEmpty { t.s("etablissementId") })
        val autres = if (e.s("etablissementId").isEmpty()) emptyList() else Store.list("enseignants").filter {
            it.s("id") != e.s("id") && it.s("etablissementId") == e.s("etablissementId") && it.arr("horaire").isNotEmpty() && norm(it.s("matiere")) == norm(e.s("matiere"))
        }.map { JSONObject().put("nom", it.s("nom")).put("horaire", it.optJSONArray("horaire")) }
        val ens = JSONObject()
        listOf("nom", "ppr", "telephone", "email", "matiere", "statut", "notes").forEach { ens.put(it, e.s(it)) }
        ens.put("horaire", e.optJSONArray("horaire") ?: JSONArray())
        return JSONObject(call(JSONObject().put("op", "controler").put("enseignant", ens).put("etablissement", JSONObject().put("cycle", et?.s("cycle") ?: "").put("type", et?.s("type") ?: ""))
            .put("autres", JSONArray(autres)).put("feuille", f).put("tolerance", t.optBoolean("tsTolerance")).put("date", Store.now())))
    }
    /** Contrôle toutes les feuilles d'une tâche ; renvoie (conformes, à examiner). */
    fun controlerTout(t: JSONObject): Pair<Int, Int> {
        val n = JSONArray(); var ok = 0; var non = 0
        t.arr("feuilles").forEach { f -> val r = controler(t, f); n.put(r); if (r.optJSONObject("controle")?.s("verdict") == "conforme") ok++ else non++ }
        t.put("feuilles", n); return ok to non
    }
    fun decider(f: JSONObject, statut: String): JSONObject =
        try { JSONObject(call(JSONObject().put("op", "decider").put("feuille", f).put("statut", statut))) } catch (_: Throwable) { f.put("statut", statut) }
    fun perime(f: JSONObject): Boolean {
        val c = f.optJSONObject("controle") ?: return false
        val e = Store.byId("enseignants", f.s("enseignantId")) ?: return false
        return try { call(JSONObject().put("op", "signature").put("horaire", e.optJSONArray("horaire") ?: JSONArray())).trim('"') != c.s("signature") } catch (_: Throwable) { false }
    }
    /** Remarque prête pour le bordereau arabe (les remarques usuelles françaises sont traduites). */
    fun arabe(txt: String): Pair<String, Boolean> =
        if (txt.isBlank()) "" to false
        else try { JSONObject(call(JSONObject().put("op", "arabe").put("texte", txt))).let { it.s("texte") to it.optBoolean("francais") } } catch (_: Throwable) { txt to false }
    /** Établissement de la tâche, retrouvé par son nom si nécessaire. */
    fun etabId(t: JSONObject): String = t.s("etablissementId").ifEmpty {
        val e = taskEtabList(t).singleOrNull() ?: return@ifEmpty ""
        e.id.ifEmpty { val k = norm(e.nom).trim(); Store.list("etablissements").firstOrNull { norm(it.s("nom")).trim() == k || norm(it.s("nomFr")).trim() == k }?.s("id") ?: "" }
    }
}

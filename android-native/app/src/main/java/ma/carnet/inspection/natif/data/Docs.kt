package ma.carnet.inspection.natif.data

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID

/**
 * Documents officiels, avec les mêmes champs que le carnet web (un document créé ici s'ouvre et se
 * régénère dans le carnet web, et inversement). Rendu en HTML (A4) : aperçu, impression et PDF
 * par le système d'impression d'Android.
 */
object Docs {
    val LABELS = linkedMapOf(
        "presence" to "Liste de présence", "compte_rendu" to "Compte-rendu de réunion",
        "observation" to "Grille d'observation", "rapport" to "Rapport de synthèse",
        "attestation" to "Attestation de présence", "lettre_information" to "Lettre d'information",
        "demande_voiture" to "Demande de voiture de service", "rapport_inspection" to "Rapport d'inspection",
        "bordereau" to "Bordereau d'envoi", "rapport_formation" to "Rapport de synthèse de la formation (modèle 4)",
        "plan_action" to "Plan d'action", "custom" to "Document personnalisé"
    )
    val FOR_TYPE = mapOf(
        "inspection" to listOf("demande_voiture", "observation", "rapport_inspection", "bordereau"),
        "visite_conseil" to listOf("demande_voiture", "observation", "rapport", "bordereau"),
        "reunion_pedagogique" to listOf("lettre_information", "presence", "compte_rendu", "attestation", "bordereau"),
        "cours_experimental" to listOf("lettre_information", "presence", "compte_rendu", "attestation", "bordereau"),
        "formation" to listOf("lettre_information", "presence", "rapport_formation", "attestation", "compte_rendu", "bordereau"),
        "reunion_distance" to listOf("lettre_information", "compte_rendu", "bordereau"),
        "reunion_administrative" to listOf("lettre_information", "compte_rendu", "bordereau"),
        "recherche_action" to listOf("rapport", "bordereau"),
        "observation_examen" to listOf("observation", "rapport", "bordereau"),
        "conception_examen" to listOf("rapport", "bordereau"),
        "validation_ts" to listOf("bordereau"),
        "titularisation" to listOf("lettre_information", "demande_voiture", "observation", "rapport_inspection", "bordereau"),
        "audit" to listOf("lettre_information", "demande_voiture", "rapport", "bordereau"),
        "autre" to listOf("rapport", "bordereau")
    )
    val RTL = setOf("presence", "compte_rendu", "attestation", "lettre_information", "bordereau", "plan_action", "demande_voiture", "rapport_formation")
    val DEFAULT_CRITERES = listOf("Préparation de la séance", "Maîtrise des contenus", "Démarche pédagogique", "Gestion de la classe",
        "Utilisation des supports didactiques", "Évaluation et rétroaction", "Participation des élèves", "Respect du timing")
    val TT_AR = mapOf("inspection" to "زيارة تفتيشية", "visite_conseil" to "زيارة تأطيرية", "reunion_pedagogique" to "لقاء تربوي",
        "cours_experimental" to "درس تجريبي", "formation" to "دورة تكوينية", "reunion_distance" to "اجتماع عن بعد",
        "reunion_administrative" to "اجتماع إداري", "recherche_action" to "بحث تدخلي", "observation_examen" to "تتبع امتحان",
        "conception_examen" to "إعداد امتحان", "validation_ts" to "المصادقة على جداول الحصص", "titularisation" to "الترسيم", "audit" to "افتحاص مؤسسة", "autre" to "نشاط تربوي")

    fun label(d: JSONObject): String = if (d.s("type") == "custom") d.s("titre").ifEmpty { "Document personnalisé" } else LABELS[d.s("type")] ?: d.s("titre").ifEmpty { d.s("type") }
    fun isRtl(d: JSONObject): Boolean = if (d.s("type") == "custom") d.optBoolean("rtl") else d.s("type") in RTL

    // ---------- champs du formulaire ----------
    enum class Kind { TEXT, AREA, DATE, TIME, SELECT }
    data class Field(val key: String, val label: String, val kind: Kind = Kind.TEXT, val ai: Boolean = false, val options: List<String> = emptyList())
    data class Col(val key: String, val label: String, val weight: Float = 1f)
    data class ListDef(val key: String, val label: String, val cols: List<Col>, val fromTeachers: Boolean = false)

    fun fields(type: String): List<Field> = when (type) {
        "presence" -> listOf(Field("objet", "Objet"), Field("lieu", "Lieu"), Field("date", "Date", Kind.DATE))
        "compte_rendu" -> listOf(Field("lieu", "Lieu"), Field("date", "Date", Kind.DATE), Field("presents", "Présents", Kind.AREA), Field("absents", "Absents"),
            Field("ordreJour", "Ordre du jour", Kind.AREA, true), Field("pointsDiscutes", "Points discutés", Kind.AREA, true), Field("decisions", "Décisions", Kind.AREA, true))
        "observation" -> listOf(Field("enseignantNom", "Enseignant(e)"), Field("classe", "Classe"), Field("matiere", "Matière"), Field("duree", "Durée"), Field("date", "Date", Kind.DATE),
            Field("pointsForts", "Points forts", Kind.AREA, true), Field("axesAmelioration", "Axes d'amélioration", Kind.AREA, true), Field("synthese", "Synthèse", Kind.AREA, true))
        "rapport" -> listOf(Field("date", "Date", Kind.DATE), Field("texte", "Rapport", Kind.AREA, true))
        "attestation" -> listOf(Field("beneficiaireNom", "Bénéficiaire"), Field("fonction", "Fonction"), Field("objet", "Objet / activité"), Field("lieu", "Lieu"),
            Field("date", "Date", Kind.DATE), Field("texteLibre", "Texte (facultatif, remplace le texte type)", Kind.AREA, true))
        "lettre_information" -> listOf(Field("destinataire", "Destinataire"), Field("objet", "Objet"), Field("date", "Date", Kind.DATE), Field("corps", "Corps de la lettre", Kind.AREA, true))
        "demande_voiture" -> listOf(Field("destinataire", "Destinataire"), Field("objet", "Objet"), Field("date", "Date", Kind.DATE), Field("heureDepart", "Heure de départ", Kind.TIME),
            Field("heureRetour", "Heure de retour", Kind.TIME), Field("destination", "Destination (facultatif)"), Field("corpsLibre", "Texte libre (facultatif)", Kind.AREA))
        "rapport_inspection" -> listOf(Field("enseignantNom", "Enseignant(e)"), Field("civilite", "Civilité", Kind.SELECT, options = listOf("M.", "Mme.")), Field("ppr", "PPR"),
            Field("cadre", "Cadre"), Field("lieu", "Établissement"), Field("localite", "Localité"), Field("classe", "Classe"), Field("matiere", "Matière"), Field("manuel", "Manuel"),
            Field("nationalite", "Nationalité"), Field("precInspection", "Précédente inspection (année)"), Field("precNote", "Note précédente"), Field("par", "Par"),
            Field("date", "Date", Kind.DATE), Field("note", "Note d'inspection (/20)"),
            Field("notesObs", "Observations de classe (notes)", Kind.AREA), Field("texte", "Rapport (texte rédigé)", Kind.AREA, true),
            Field("constats", "Constats", Kind.AREA, true), Field("recommandations", "Recommandations", Kind.AREA, true))
        "bordereau" -> listOf(Field("destinataire", "Destinataire"), Field("reference", "Référence"), Field("objet", "Objet"), Field("date", "Date", Kind.DATE), Field("observations", "Observations", Kind.AREA))
        "rapport_formation" -> listOf(Field("date", "التاريخ — Date", Kind.DATE), Field("lieu", "المكان — Lieu"), Field("objet", "الموضوع — Thème"),
            Field("organisateur", "الجهة المنظمة — Organisateur"), Field("formateurs", "المكون(ون) — Formateur(s)"), Field("cible", "الفئة المستفيدة — Public"), Field("nombre", "العدد — Nombre"),
            Field("objectifs", "الأهداف — Objectifs", Kind.AREA, true), Field("axes", "المحاور — Axes", Kind.AREA, true), Field("conclusions", "الخلاصات — Conclusions", Kind.AREA, true),
            Field("evalFormation", "Taux d'évaluation : التكوين"), Field("evalMethodologie", "Taux d'évaluation : المنهجية"), Field("evalGenerale", "Taux d'évaluation : التقييم العام"),
            Field("recommandations", "التوصيات والاقتراحات — Recommandations", Kind.AREA, true))
        "plan_action" -> listOf(Field("objet", "Objet"), Field("lieu", "Lieu"), Field("date", "Date", Kind.DATE), Field("contexte", "Contexte", Kind.AREA, true), Field("objectifs", "Objectifs", Kind.AREA, true))
        "custom" -> listOf(Field("titre", "Titre"), Field("date", "Date", Kind.DATE), Field("corps", "Contenu (balises {{…}})", Kind.AREA))
        else -> listOf(Field("date", "Date", Kind.DATE))
    }

    /** Longueur maximale des rubriques qui doivent tenir dans une case du formulaire officiel (0 = libre). */
    private val MAXLEN = mapOf(
        "rapport_inspection" to mapOf("enseignantNom" to 45, "cadre" to 45, "lieu" to 60, "localite" to 30, "classe" to 20, "matiere" to 30, "manuel" to 45, "ppr" to 12,
            "nationalite" to 20, "par" to 30, "note" to 6, "precNote" to 6, "precInspection" to 10, "constats" to 1200, "recommandations" to 900, "texte" to 2600),
        "rapport_formation" to mapOf("objet" to 140, "lieu" to 80, "organisateur" to 80, "formateurs" to 120, "cible" to 80, "nombre" to 6,
            "objectifs" to 700, "axes" to 700, "conclusions" to 900, "recommandations" to 700, "evalFormation" to 10, "evalMethodologie" to 10, "evalGenerale" to 10),
        "attestation" to mapOf("beneficiaireNom" to 60, "fonction" to 50, "objet" to 160, "lieu" to 80, "texteLibre" to 700),
        "lettre_information" to mapOf("destinataire" to 80, "objet" to 140, "corps" to 1600),
        "demande_voiture" to mapOf("destinataire" to 80, "objet" to 120, "destination" to 120, "corpsLibre" to 600),
        "observation" to mapOf("enseignantNom" to 50, "classe" to 20, "matiere" to 30, "duree" to 15, "pointsForts" to 700, "axesAmelioration" to 700, "synthese" to 900),
        "bordereau" to mapOf("destinataire" to 80, "reference" to 40, "objet" to 160, "observations" to 300),
        "presence" to mapOf("objet" to 140, "lieu" to 80)
    )
    private val COLLEN = mapOf("nom" to 40, "ppr" to 12, "etablissement" to 45, "designation" to 80, "nombre" to 6, "observation" to 60, "action" to 140, "responsable" to 40, "echeance" to 20)
    fun maxLen(type: String, key: String): Int = MAXLEN[type]?.get(key) ?: 0

    /** Tronque proprement (sur un mot, avec « … ») un texte trop long pour sa case. */
    fun fit(text: String, max: Int): String {
        if (max <= 0 || text.length <= max) return text
        val cut = text.take(max - 1); val sp = cut.lastIndexOf(' ')
        return (if (sp > max * 0.7) cut.take(sp) else cut).trimEnd(' ', ',', ';', ':') + "…"
    }

    /** Copie du document dont toutes les rubriques respectent la taille des cases. */
    fun fitted(d: JSONObject): JSONObject {
        val c = JSONObject(d.toString()); val type = d.s("type")
        MAXLEN[type]?.forEach { (k, m) -> if (c.has(k) && !c.isNull(k)) c.put(k, fit(c.s(k), m)) }
        lists(type).forEach { L -> c.optJSONArray(L.key)?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { r -> L.cols.forEach { col -> COLLEN[col.key]?.let { m -> r.put(col.key, fit(r.s(col.key), m)) } } } } }
        return c
    }

    fun lists(type: String): List<ListDef> = when (type) {
        "presence" -> listOf(ListDef("participants", "Participants", listOf(Col("nom", "Nom et prénom", 2f), Col("ppr", "PPR"), Col("etablissement", "Établissement", 2f)), true))
        "compte_rendu" -> listOf(ListDef("actions", "Plan d'action", listOf(Col("action", "Action", 2f), Col("responsable", "Responsable"), Col("echeance", "Échéance"))))
        "bordereau" -> listOf(ListDef("pieces", "Pièces envoyées", listOf(Col("designation", "Désignation", 2f), Col("nombre", "Nombre", 0.6f), Col("observation", "Observation", 1.4f))))
        "plan_action" -> listOf(ListDef("actions", "Actions", listOf(Col("action", "Action", 2f), Col("responsable", "Responsable"), Col("echeance", "Échéance"))))
        else -> emptyList()
    }

    // ---------- document par défaut (comme buildDefaultDoc du carnet web) ----------
    fun presenceRow(e: JSONObject?, inv: JSONObject?): JSONObject {
        val etId = e?.s("etablissementId") ?: ""
        val et = Store.byId("etablissements", etId)
        val etNom = et?.let { it.s("nomAr").ifEmpty { it.s("nom") } } ?: (inv?.s("etablissementNom") ?: "")
        return JSONObject().put("nom", e?.s("nom") ?: inv?.s("nom") ?: "").put("ppr", e?.s("ppr")?.ifEmpty { inv?.s("ppr") ?: "" } ?: inv?.s("ppr") ?: "").put("etablissement", etNom)
    }

    fun defaultDoc(task: JSONObject, type: String, tpl: JSONObject? = null): JSONObject {
        val d = JSONObject().put("id", UUID.randomUUID().toString()).put("taskId", task.s("id")).put("type", type)
            .put("titre", LABELS[type] ?: type).put("date", task.s("echeance").ifEmpty { LocalDate.now().toString() })
        val inv = task.arr("invites"); val p = Store.profil()
        val ens = Store.byId("enseignants", task.s("enseignantId"))
        // plusieurs établissements : aucun n'est le lieu de l'activité, le champ « Lieu » reste à compléter
        val lieu = task.s("lieu").ifEmpty { taskEtabList(task).singleOrNull()?.nom ?: "" }
        when (type) {
            "presence" -> {
                val rows = JSONArray()
                if (inv.isNotEmpty()) inv.forEach { rows.put(presenceRow(Store.byId("enseignants", it.s("enseignantId")), it)) }
                else Store.list("enseignants").filter { it.s("etablissementId") == task.s("etablissementId") && task.s("etablissementId").isNotEmpty() }.forEach { rows.put(presenceRow(it, null)) }
                d.put("objet", task.s("titre")).put("lieu", lieu).put("participants", rows)
            }
            "compte_rendu" -> d.put("lieu", lieu).put("presents", inv.joinToString(", ") { it.s("nom") }).put("absents", "").put("ordreJour", "")
                .put("pointsDiscutes", "").put("decisions", "").put("actions", JSONArray())
            "observation" -> {
                val crit = JSONArray()
                val list = Store.root.optJSONObject("templates")?.optJSONArray("criteres")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: DEFAULT_CRITERES
                list.forEach { crit.put(JSONObject().put("nom", it).put("note", "").put("commentaire", "")) }
                d.put("enseignantNom", taskEnsName(task)).put("classe", "").put("matiere", ens?.s("matiere") ?: "").put("duree", "").put("criteres", crit)
                    .put("pointsForts", "").put("axesAmelioration", "").put("synthese", "").put("variante", "standard").put("seance", "normale")
            }
            "rapport" -> d.put("texte", "")
            "attestation" -> d.put("beneficiaireNom", taskEnsName(task)).put("fonction", "Enseignant(e)").put("objet", task.s("titre")).put("lieu", lieu).put("texteLibre", "")
            "demande_voiture" -> d.put("destinataire", "المدير الإقليمي").put("objet", "طلب سيارة المصلحة").put("heureDepart", taskTime(task)).put("heureRetour", task.s("heureFin")).put("destination", "").put("corpsLibre", "")
            "lettre_information" -> {
                d.put("destinataire", "المدير الإقليمي").put("objet", TT_AR[Ref.type(task)]?.let { it + if (Ref.type(task) == "formation" && task.s("modalite") == "distance") " عن بعد" else "" } ?: task.s("titre")).put("lieu", lieu)
                d.put("invites", JSONArray(inv.map { it }))
                val quand = dateAr(task.s("echeance")) + (if (taskTime(task).isNotEmpty()) " على الساعة " + taskTime(task) else "")
                if (Ref.type(task) == "titularisation") {
                    // titularisation : la planification du mois est jointe à la lettre (tableau recalculé à chaque affichage)
                    d.put("objet", "إجراء مقابلات الترسيم").put("invites", JSONArray())
                    d.put("corps", "يشرفني أن أخبركم بأنه تقرر إجراء مقابلات الترسيم الخاصة بالأساتذة المتمرنين - مادة " + p.s("matiereAr").ifEmpty { "اللغة الفرنسية" } +
                        "، وفق الجدولة الزمنية المبينة في الجدول أسفله، وذلك لاتخاذ الإجراءات اللازمة.")
                } else
                d.put("corps", if (inv.isNotEmpty())
                    "يشرفني أن أطلب منكم دعوة السيدات والسادة الأساتذة الواردة أسماؤهم في الجدول أسفله لحضور " + (TT_AR[Ref.type(task)] ?: "لقاء تربوي") + " يوم " + quand + (if (lieu.isNotEmpty()) " ب" + lieu else "") + "."
                else "يشرفني أن أخبركم بأنني سأقوم ب" + (TT_AR[Ref.type(task)] ?: "زيارة تربوية") + " يوم " + quand + (if (lieu.isNotEmpty()) " ب" + lieu else "") + ".")
            }
            "rapport_inspection" -> {
                d.put("enseignantNom", taskEnsName(task)).put("lieu", taskEtabName(task).ifEmpty { lieu }).put("classe", "").put("matiere", ens?.s("matiere") ?: "")
                    .put("appreciation", task.s("noteGlobale")).put("constats", "").put("recommandations", "").put("ppr", ens?.s("ppr") ?: "").put("cadre", ens?.s("cadre") ?: "")
                    .put("civilite", when (ens?.s("genre")) { "F" -> "Mme."; "H" -> "M."; else -> "" }).put("localite", p.s("province")).put("manuel", "").put("nationalite", "Marocaine")
                    .put("precInspection", "").put("precNote", "").put("par", "Nous-même").put("note", "").put("notesObs", "").put("pistesObs", "").put("texte", "").put("redacteur", p.s("nomSignature"))
                if (ens != null) d.put("enseignantId", ens.s("id"))
                val prev = ens?.let { ensInspections(it).firstOrNull() }
                if (prev != null) { d.put("precInspection", prev.date.take(4)); d.put("precNote", prev.note) }
                if (Ref.type(task) == "titularisation") { d.put("classe", task.s("classe")); d.put("note", task.s("noteTitularisation")) }
            }
            "bordereau" -> d.put("destinataire", "المدير الإقليمي").put("reference", "").put("objet", task.s("titre"))
                .put("pieces", JSONArray().put(JSONObject().put("designation", task.s("titre")).put("nombre", "1").put("observation", ""))).put("observations", "")
            "rapport_formation" -> {
                val fo = task.optJSONObject("formation") ?: JSONObject()
                d.put("lieu", lieu).put("objet", fo.s("sujet").ifEmpty { task.s("titre") }).put("organisateur", fo.s("organisateur")).put("formateurs", fo.s("formateurs"))
                    .put("cible", fo.s("cible")).put("nombre", fo.s("nombre").ifEmpty { if (inv.isNotEmpty()) inv.size.toString() else "" })
                    .put("objectifs", fo.s("objectifs")).put("axes", fo.s("axes")).put("conclusions", "").put("recommandations", "")
                    .put("evalFormation", "").put("evalMethodologie", "").put("evalGenerale", "")
            }
            "plan_action" -> d.put("lieu", lieu).put("objet", task.s("titre")).put("contexte", "").put("objectifs", "").put("actions", JSONArray())
            "custom" -> if (tpl != null) d.put("templateId", tpl.s("id")).put("titre", tpl.s("nom")).put("corps", tpl.s("corps")).put("rtl", tpl.optBoolean("rtl"))
        }
        // modèle de document personnalisé (Paramètres → Modèles) : textes de départ et zones IA
        if (type != "custom") Store.root.optJSONObject("templates")?.optJSONObject("docTemplates")?.optJSONObject(type)?.let { dt ->
            val vals = CustomTpl.values(d, task)
            dt.optJSONObject("fields")?.let { f -> f.keys().forEach { k -> val txt = f.s(k); if (txt.isNotBlank() && d.s(k).isBlank()) d.put(k, CustomTpl.apply(txt, vals)) } }
            dt.optJSONArray("aiZones")?.let { z -> if (z.length() > 0) { d.put("aiZones", JSONArray(z.toString())); d.put("aiValues", JSONObject()) } }
        }
        return d
    }

    // ---------- outils ----------
    private val MOIS_AR = listOf("يناير", "فبراير", "مارس", "أبريل", "ماي", "يونيو", "يوليوز", "غشت", "شتنبر", "أكتوبر", "نونبر", "دجنبر")
    private val JOURS_AR = listOf("الإثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")
    fun dateAr(iso: String): String { val d = parseDate(iso) ?: return ".................."; return JOURS_AR[d.dayOfWeek.value - 1] + " " + "%02d".format(d.dayOfMonth) + " " + MOIS_AR[d.monthValue - 1] + " " + d.year }

    fun h(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    fun para(s: String): String = s.split(Regex("\\n+")).filter { it.isNotBlank() }.joinToString("") { "<p>" + h(it.trim()) + "</p>" }.ifEmpty { "<p>&nbsp;</p>" }

    /** Images du profil (logo, signature, cachet) récupérées depuis Drive (voir Paramètres). */
    fun imgFile(ctx: Context, key: String) = File(ctx.filesDir, "img_$key.bin")
    fun imgData(ctx: Context, key: String): String? {
        val f = imgFile(ctx, key); if (!f.exists() || f.length() == 0L) return null
        val b = f.readBytes()
        val mime = if (b.size > 3 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()) "image/png" else "image/jpeg"
        return "data:$mime;base64," + Base64.encodeToString(b, Base64.NO_WRAP)
    }

    /**
     * Le logo porte-t-il déjà l'académie et la direction provinciale ? Choix du profil (logoComplet), sinon d'après sa
     * forme (un en-tête complet est environ deux fois plus large que haut). Même règle sur le web et le Mac.
     */
    fun logoComplet(ctx: Context): Boolean {
        val f = imgFile(ctx, "logo"); if (!f.exists() || f.length() == 0L) return false
        (Store.profil().opt("logoComplet") as? Boolean)?.let { return it }
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, o)
        return o.outHeight > 0 && o.outWidth.toDouble() / o.outHeight in 1.4..3.0
    }
    /** Logo des Paramètres, ou en-tête du ministère livré avec l'application. */
    fun logoImg(ctx: Context): String = imgData(ctx, "logo")?.let { "<img src=\"$it\" style=\"max-height:${if (logoComplet(ctx)) 34 else 26}mm;max-width:120mm\">" }
        ?: "<img src=\"entete-ministere.png\" style=\"width:80mm\">"

    fun header(ctx: Context, rtl: Boolean): String {
        val p = Store.profil()
        val img = logoImg(ctx)
        if (logoComplet(ctx)) return "<div class=\"hd\">$img</div>"
        val acad = p.s("academieAr").ifEmpty { "فاس- مكناس" }; val prov = p.s("provinceAr").ifEmpty { "صفرو" }
        return "<div class=\"hd\">$img" +
            (if (rtl) "<div class=\"b\">الأكاديمية الجهوية للتربية والتكوين لجهة ${h(acad)}</div><div class=\"b\">المديرية الإقليمية ب${h(prov)}</div>"
             else "<div class=\"b\">Académie Régionale d'Éducation et de Formation – ${h(p.s("academieRegionale").ifEmpty { "Fès-Meknès" })}</div><div class=\"b\">Direction Provinciale de ${h(p.s("province").ifEmpty { "Sefrou" })}</div>") + "</div>"
    }

    private fun signature(ctx: Context, rtl: Boolean, label: String): String {
        val sig = imgData(ctx, "signature"); val cachet = imgData(ctx, "cachet")
        val imgs = listOfNotNull(sig?.let { "<img src=\"$it\" style=\"max-height:22mm;max-width:55mm\">" }, cachet?.let { "<img src=\"$it\" style=\"max-height:28mm;max-width:40mm\">" }).joinToString(" ")
        return "<div class=\"sig\" style=\"text-align:${if (rtl) "left" else "right"}\"><div class=\"b\">${h(label)}</div>$imgs</div>"
    }

    /** « حرر ب… في … » / « Fait à …, le … » (lieu = direction provinciale du profil) — comme le carnet Mac. */
    fun faitText(rtl: Boolean, iso: String): String {
        val p = Store.profil()
        return if (rtl) "حرر ب" + p.s("provinceAr").ifEmpty { "صفرو" } + " في : " + dateAr(iso)
               else "Fait à " + p.s("province").ifEmpty { "Sefrou" } + ", le " + fmtDate(iso)
    }
    fun faitA(rtl: Boolean, iso: String): String = "<p class=\"fait\" style=\"text-align:${if (rtl) "left" else "right"}\">${h(faitText(rtl, iso))}</p>"
    /** Bloc d'expéditeur des correspondances arabes : expéditeur à droite, lieu et date à gauche. */
    fun senderBlock(lines: List<String>, iso: String): String =
        "<table class=\"exp\"><tr><td>" + lines.joinToString("") { "<p class=\"b\">${h(it)}</p>" } +
            "</td><td style=\"text-align:left\"><p>${h(faitText(true, iso))}</p></td></tr></table>"
    /** Nom arabe d'un(e) enseignant(e) dans les documents arabes (repli sur le nom saisi). */
    fun ensNomAr(id: String?, fallback: String): String = Store.byId("enseignants", id ?: "")?.s("nomAr")?.ifBlank { null } ?: fallback

    fun table(headers: List<String>, rows: List<List<String>>, widths: List<Int>? = null): String {
        val sb = StringBuilder("<table class=\"t\"><thead><tr>")
        headers.forEachIndexed { i, x -> sb.append("<th").append(widths?.getOrNull(i)?.let { " style=\"width:$it%\"" } ?: "").append(">").append(h(x)).append("</th>") }
        sb.append("</tr></thead><tbody>")
        rows.forEach { r -> sb.append("<tr>"); r.forEach { c -> sb.append("<td>").append(h(c).replace("\n", "<br>")).append("</td>") }; sb.append("</tr>") }
        if (rows.isEmpty()) sb.append("<tr>").append(headers.joinToString("") { "<td>&nbsp;</td>" }).append("</tr>")
        return sb.append("</tbody></table>").toString()
    }

    val CSS = """
        @page { size: A4; margin: 15mm; }
        body { font-family: 'Noto Naskh Arabic', 'Droid Arabic Naskh', Arial, sans-serif; font-size: 12.5pt; color: #000; margin: 0; }
        .hd { text-align: center; margin-bottom: 6mm; } .hd .b { font-weight: bold; font-size: 10.5pt; }
        h1 { text-align: center; font-size: 17pt; margin: 6mm 0 5mm; }
        h2 { font-size: 13pt; margin: 5mm 0 2mm; }
        p { margin: 0 0 2mm; text-align: justify; line-height: 1.45; }
        .b { font-weight: bold; }
        .meta { margin: 2mm 0 4mm; } .meta div { margin: 1mm 0; }
        table.t { width: 100%; border-collapse: collapse; margin: 2mm 0 4mm; table-layout: fixed; }
        td, th, p, div { overflow-wrap: anywhere; word-break: break-word; }
        img { max-width: 100%; }
        table.t th, table.t td { border: 1px solid #000; padding: 1.6mm 2mm; vertical-align: top; font-size: 11pt; }
        table.t th { background: #eee; }
        .sig { margin-top: 12mm; } .box { border: 1.5px solid #000; padding: 3mm; text-align: center; font-size: 15pt; font-weight: bold; margin: 3mm 0; }
        .lbl { background: #f2f2f2; font-weight: bold; width: 20%; }
        thead { display: table-header-group; }
        tr, .sig, .box, .fait { page-break-inside: avoid; }
        h1, h2 { page-break-after: avoid; }
        h1 { letter-spacing: 0.3pt; }
        h2 { border-bottom: 0.6pt solid #000; padding-bottom: 1mm; }
        .fait { margin-top: 7mm; }
        .small { font-size: 9.5pt; color: #222; }
        .num { text-align: center; }
        table.exp { width: 100%; border: none; margin-bottom: 4mm; } table.exp td { border: none; vertical-align: top; width: 50%; padding: 0; }
        .att { font-size: 14pt; line-height: 2; margin-top: 8mm; } .att p { line-height: 2; }
        .tsum { margin: 1mm 0 3mm; font-size: 11pt; }
    """.trimIndent()

    /** Enveloppe une page HTML A4 (utilisé aussi par les listes et le programme annuel). */
    fun page(body: String, rtl: Boolean, landscape: Boolean = false): String =
        "<!DOCTYPE html><html dir=\"${if (rtl) "rtl" else "ltr"}\" lang=\"${if (rtl) "ar" else "fr"}\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><style>$CSS\n" + Fonts.css(rtl) +
            (if (landscape) "\n@page { size: A4 landscape; margin: 12mm; }" else "") + "</style></head><body>$body</body></html>"

    // ---------- planification des titularisations (« جدولة امتحان التأهيل المهني ») ----------
    /** Tâches de titularisation d'un mois (« AAAA-MM »), par date puis heure. */
    fun tituTasks(ym: String): List<JSONObject> = Store.list("tasks").filter { Ref.type(it) == "titularisation" && it.s("echeance").startsWith(ym) }
        .sortedWith(compareBy({ it.s("echeance") }, { it.s("heureDebut").ifEmpty { it.s("heure") } }))

    /** « 10:00 » → « 10 صباحا », « 14:30 » → « 2:30 مساء ». */
    fun heureAr(hm: String): String {
        val m = Regex("^(\\d{1,2})(?::(\\d{2}))?").find(hm) ?: return hm
        val hh = m.groupValues[1].toInt(); val mm = m.groupValues[2].toIntOrNull() ?: 0
        val h12 = if (hh > 12) hh - 12 else hh
        return "$h12" + (if (mm > 0) ":" + "%02d".format(mm) else "") + " " + (if (hh < 12) "صباحا" else if (hh == 12) "زوالا" else "مساء")
    }

    /** Planification du mois, même modèle que le carnet web et Mac : stagiaires (date, heure, jury), puis membres des jurys et leurs dates de passage. */
    /** Session de titularisation d'une tâche : titularisations rapprochées (≤ 30 jours entre deux dates consécutives), même sur deux mois. */
    fun tituSession(t: JSONObject): List<JSONObject> {
        val all = Store.list("tasks").filter { Ref.type(it) == "titularisation" && parseDate(it.s("echeance")) != null }
            .sortedWith(compareBy({ it.s("echeance") }, { it.s("heureDebut").ifEmpty { it.s("heure") } }))
        val groups = mutableListOf<MutableList<JSONObject>>()
        for (x in all) {
            val last = groups.lastOrNull()?.lastOrNull()
            val gap = if (last == null) 999L else java.time.temporal.ChronoUnit.DAYS.between(parseDate(last.s("echeance")), parseDate(x.s("echeance")))
            if (last != null && gap <= 30) groups.last().add(x) else groups.add(mutableListOf(x))
        }
        val ref = parseDate(t.s("echeance"))
        return groups.firstOrNull { g -> g.any { it.s("id") == t.s("id") } }
            ?: groups.firstOrNull { g -> ref != null && g.any { kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(ref, parseDate(it.s("echeance")))) <= 30 } }
            ?: listOf(t)
    }
    fun tituSessionLabel(list: List<JSONObject>): String {
        val ds = list.map { it.s("echeance") }.filter { it.isNotEmpty() }.sorted()
        if (ds.isEmpty()) return ""
        return if (ds.first() == ds.last()) "le " + fmtDate(ds.first()) else "du " + fmtDate(ds.first()) + " au " + fmtDate(ds.last())
    }

    /** Récapitulatif de la session (même tableau que le carnet Mac et web) : candidat, PPR, matière, établissement, date, jury, note, décision. */
    fun recapTitularisationHtml(ctx: Context, list: List<JSONObject>): String {
        val p = Store.profil()
        val rows = list.mapIndexed { i, t ->
            val e = Store.byId("enseignants", t.s("enseignantId"))
            listOf("${i + 1}", taskEnsName(t), e?.s("ppr") ?: "", e?.s("matiere") ?: "", taskEtabName(t), fmtDate(t.s("echeance")) + t.s("heureDebut").let { if (it.isEmpty()) "" else " $it" },
                t.arr("jury").filter { it.s("nom").isNotBlank() }.joinToString("\n") { it.s("nom") },
                t.s("noteTitularisation").let { if (it.isEmpty()) "" else "$it/20" },
                Ref.TITU_DECISIONS[t.s("decision")] ?: (if (Ref.statut(t) in Ref.DONE) "—" else "À venir"))
        }
        fun n(k: String) = list.count { it.s("decision") == k }
        val body = header(ctx, false) + "<h1>Récapitulatif de la session de titularisation — ${h(tituSessionLabel(list))}</h1>" +
            table(listOf("N°", "Enseignant(e)", "PPR", "Matière", "Établissement", "Date", "Membres du jury", "Note", "Décision"), rows, listOf(4, 16, 8, 9, 15, 10, 22, 6, 10)) +
            "<p class=\"b\">Total : ${list.size} — Admis(e)s : ${n("admis")} — Ajourné(e)s : ${n("ajourne")} — Reportées : ${n("reporte")} — Sans décision : ${list.count { it.s("decision").isEmpty() }}</p>" +
            faitA(false, LocalDate.now().toString()) +
            signature(ctx, false, p.s("nomSignature").ifEmpty { "L'inspecteur(trice) pédagogique" })
        return page(body, false, landscape = true)
    }

    fun planningTitularisationHtml(ctx: Context, list: List<JSONObject>, year: String): String {
        val p = Store.profil()
        fun nomAr(id: String, fb: String) = Store.byId("enseignants", id)?.let { it.s("nomAr").ifEmpty { it.s("nom") } } ?: fb
        fun etabAr(id: String, fb: String) = Store.byId("etablissements", id)?.let { it.s("nomAr").ifEmpty { it.s("nom") } } ?: fb
        val rows = list.mapIndexed { i, t ->
            val e = Store.byId("enseignants", t.s("enseignantId"))
            val jury = t.arr("jury").filter { it.s("nom").isNotBlank() }.map { nomAr(it.s("enseignantId"), it.s("nom")) }
            listOf("${i + 1}", nomAr(t.s("enseignantId"), taskEnsName(t)), e?.s("ppr") ?: "", etabAr(t.s("etablissementId"), taskEtabName(t)),
                dateAr(t.s("echeance")), heureAr(t.s("heureDebut").ifEmpty { t.s("heure") }), jury.joinToString("\n"))
        }
        data class Member(val nom: String, val ppr: String, val etab: String, val dates: MutableList<String>)
        val members = linkedMapOf<String, Member>()
        list.forEach { t ->
            t.arr("jury").filter { it.s("nom").isNotBlank() }.forEach { m ->
                val key = m.s("enseignantId").ifEmpty { norm(m.s("nom")) }
                val e = Store.byId("enseignants", m.s("enseignantId"))
                val mb = members.getOrPut(key) { Member(nomAr(m.s("enseignantId"), m.s("nom")), e?.s("ppr") ?: "", etabAr(m.s("etablissementId").ifEmpty { e?.s("etablissementId") ?: "" }, m.s("etablissementNom")), mutableListOf()) }
                if (t.s("echeance").isNotEmpty() && t.s("echeance") !in mb.dates) mb.dates.add(t.s("echeance"))
            }
        }
        val ncom = maxOf(1, members.values.maxOfOrNull { it.dates.size } ?: 1)
        val mRows = members.values.map { m -> val ds = m.dates.sorted(); listOf(m.nom, m.ppr, m.etab) + (0 until ncom).map { k -> ds.getOrNull(k)?.let { dateAr(it) } ?: "" } }
        val body = header(ctx, true) +
            "<h1>جدولة امتحان التأهيل المهني ${h(year)}</h1><p style=\"text-align:center;font-weight:bold;margin-top:-2mm\">مادة : ${h(p.s("matiereAr").ifEmpty { "اللغة الفرنسية" })}</p>" +
            table(listOf("الرقم الترتيبي", "الاسم والنسب", "رقم التأجير", "المؤسسة", "التاريخ", "التوقيت", "أعضاء اللجنة"), rows, listOf(8, 17, 10, 19, 17, 10, 19)) +
            "<h2 style=\"margin-top:6mm\">أعضاء اللجن</h2>" +
            table(listOf("الأستاذ(ة)", "رقم التأجير", "المؤسسة") + (1..ncom).map { "لجنة $it" }, mRows) +
            faitA(true, LocalDate.now().toString()) +
            signature(ctx, true, "المفتش(ة) التربوي(ة) : " + p.s("nomAr").ifEmpty { p.s("nomSignature") })
        return page(body, true)
    }

    // ---------- convocations de titularisation (candidat, membres du jury) ----------
    const val TITU_REFS_DEFAULT = "المرسوم رقم 2.24.140 الصادر في 13 من شعبان 1445 الموافق ل 23 فبراير 2024 في شأن النظام الأساسي الخاص بموظفي الوزارة المكلفة بالتربية الوطنية.\n" +
        "قرار وزير التربية الوطنية والتعليم الأولي والرياضة رقم 1074.24 الصادر في 14 من شوال 1445 (23 أبريل 2024) في شأن تحديد كيفيات وإجراءات ترسيم الموظفين المتمرنين الخاضعين للنظام الأساسي الخاص بموظفي الوزارة المكلفة بالتربية الوطنية.\n" +
        "المذكرة الوزارية تحت عدد 206/24 بتاريخ 29 يوليوز 2024."
    private const val CV_CSS = "<style>.cv-to{margin:4mm 0 5mm;text-align:center}.cv-to p{margin:0 0 1.5mm;font-weight:bold;text-align:center}.cv-obj{font-size:14pt;font-weight:bold;margin:3mm 0}" +
        "table.cv-ref{border:none;margin:0 0 4mm;width:100%}table.cv-ref td{border:none;vertical-align:top;padding:0 0 0 2mm;font-size:11pt}table.cv-ref td.k{width:16mm;font-weight:bold;font-size:13pt}" +
        ".cv-salut{text-align:center;font-weight:bold;font-size:13.5pt;margin:4mm 0}.cv-dir{margin-top:12mm;text-align:left;font-weight:bold;padding-left:15mm}.pb{page-break-before:always}</style>"
    private const val SALUT = "<p class=\"cv-salut\">سلام تام بوجود مولانا الإمام المؤيد بالله</p>"
    private const val DIRECTEUR = "<p class=\"cv-dir\">المدير(ة) الإقليمي(ة)</p>"
    private fun tNomAr(id: String, fb: String) = Store.byId("enseignants", id)?.let { it.s("nomAr").ifEmpty { it.s("nom") } } ?: fb
    private fun tEtabAr(id: String, fb: String) = Store.byId("etablissements", id)?.let { it.s("nomAr").ifEmpty { it.s("nom") } } ?: fb
    private fun matAr() = Store.profil().s("matiereAr").ifEmpty { "اللغة الفرنسية" }
    private fun refsHtml(): String {
        val lines = Store.profil().s("tituReferences").ifEmpty { TITU_REFS_DEFAULT }.split("\n").map { it.trim().removePrefix("-").trim() }.filter { it.isNotEmpty() }
        return "<table class=\"cv-ref\"><tr><td class=\"k\"><u>المرجع</u> :</td><td>" + lines.joinToString("") { "<div>- ${h(it)}</div>" } + "</td></tr></table>"
    }
    fun cadreAr(e: JSONObject?): String {
        if (e == null) return "أستاذ(ة)"
        if (Regex("[\\u0600-\\u06FF]").containsMatchIn(e.s("cadre"))) return e.s("cadre")
        val et = Store.byId("etablissements", e.s("etablissementId"))?.s("cycle") ?: ""
        return when (ensCycle(e).ifEmpty { et }) {
            "primaire" -> "أستاذ(ة) التعليم الابتدائي"; "college" -> "أستاذ(ة) التعليم الثانوي الإعدادي"
            "qualifiant", "college_qualifiant" -> "أستاذ(ة) التعليم الثانوي التأهيلي"; else -> "أستاذ(ة)"
        }
    }
    private fun quandAr(t: JSONObject): String { val hm = t.s("heureDebut").ifEmpty { t.s("heure") }; return "يوم " + dateAr(t.s("echeance")) + (if (hm.isEmpty()) "" else " على الساعة " + heureAr(hm)) }

    /** Convocation du candidat (استدعاء لاجتياز مقابلة لأجل الترسيم), même modèle que le carnet web et Mac. */
    fun convocationCandidatHtml(ctx: Context, t: JSONObject): String {
        val e = Store.byId("enseignants", t.s("enseignantId"))
        val etab = tEtabAr(t.s("etablissementId").ifEmpty { e?.s("etablissementId") ?: "" }, taskEtabName(t))
        val b = header(ctx, true) + CV_CSS +
            "<div class=\"cv-to\"><p>إلى</p><p>السيد(ة) : ${h(tNomAr(t.s("enseignantId"), taskEnsName(t)))}</p><p>رقم التأجير : ${h(e?.s("ppr") ?: "")}</p>" +
            "<p>الإطار : ${h(cadreAr(e))}</p><p>التخصص : ${h(matAr())}</p><p>تحت إشراف السيد(ة) : مدير(ة) ${h(etab)}</p></div>" +
            "<p class=\"cv-obj\"><u>الموضوع</u> : استدعاء لاجتياز مقابلة لأجل الترسيم.</p>" + refsHtml() + SALUT +
            "<p>وبعد، فعلاقة بالموضوع والمرجع المشار إليهما أعلاه، يشرفني إخباركم أنكم مدعوون لاجتياز مقابلة لأجل الترسيم وفق ما هو محدد في قرار وزير التربية الوطنية والتعليم الأولي والرياضة المشار إليه في المرجع أعلاه، وذلك ${h(quandAr(t))} ب${h(etab)}.</p>" +
            "<p>للإشارة فإن مقابلة الترسيم ستشتمل على :</p><p>✓ تقديم ومناقشة درس؛<br>✓ مناقشة الملف التربوي؛<br>✓ تقييم الملف الإداري.</p>" +
            "<p class=\"cv-salut\">وتقبلوا أزكى التحيات، والسلام.</p>" + DIRECTEUR
        return page(b, true)
    }

    /** Convocations des membres du jury (تكليف بمهمة) : une page par membre, avec toutes ses séances du mois. */
    fun convocationsJuryHtml(ctx: Context, t: JSONObject): String {
        val all = tituSession(t)
        fun key(m: JSONObject) = m.s("enseignantId").ifEmpty { norm(m.s("nom")) }
        val pages = t.arr("jury").filter { it.s("nom").isNotBlank() }.mapIndexed { idx, m ->
            val e = Store.byId("enseignants", m.s("enseignantId"))
            val mine = all.filter { x -> x.arr("jury").any { key(it) == key(m) } }
            val rows = mine.mapIndexed { i, x ->
                listOf("${i + 1}", tEtabAr(x.s("etablissementId"), taskEtabName(x)), tNomAr(x.s("enseignantId"), taskEnsName(x)), Store.byId("enseignants", x.s("enseignantId"))?.s("ppr") ?: "",
                    dateAr(x.s("echeance")), heureAr(x.s("heureDebut").ifEmpty { x.s("heure") }),
                    x.arr("jury").filter { it.s("nom").isNotBlank() }.joinToString("\n") { tNomAr(it.s("enseignantId"), it.s("nom")) })
            }
            val ppr = e?.s("ppr") ?: ""
            "<div class=\"${if (idx > 0) "pb" else ""}\">" + header(ctx, true) +
                "<div class=\"cv-to\"><p>إلى :</p><p>السيد(ة) : ${h(tNomAr(m.s("enseignantId"), m.s("nom")))}${if (ppr.isEmpty()) "" else " (رت : ${h(ppr)})"}</p>" +
                "<p>${h(cadreAr(e))} - مادة ${h(matAr())}</p><p>على يد السيد(ة) مدير(ة) ${h(tEtabAr(m.s("etablissementId").ifEmpty { e?.s("etablissementId") ?: "" }, m.s("etablissementNom")))}</p></div>" +
                "<p class=\"cv-obj\"><u>الموضوع</u> : تكليف بمهمة</p>" + refsHtml() + SALUT +
                "<p>وبعد، فعلاقة بالموضوع والمرجع المشار إليهما أعلاه، يشرفني إخباركم أنه تقرر تكليفكم بعضوية لجنة إجراء مقابلات الترسيم الخاصة بالأساتذة المتمرنين - مادة ${h(matAr())}، المزمع تنظيمها وفق الجدولة الزمنية الآتية :</p>" +
                table(listOf("ر.ت", "مركز اللجنة", "الأستاذ(ة) المقترح(ة) للترسيم", "رقم التأجير", "التاريخ", "التوقيت", "أسماء الأساتذة أعضاء لجنة الترسيم"), rows, listOf(6, 18, 17, 11, 17, 10, 21)) +
                "<p>مع متمنياتي لكم بالتوفيق في هذه المهمة.</p><p class=\"cv-salut\">مع أزكى التحيات، والسلام.</p>" + DIRECTEUR + "</div>"
        }
        return page(CV_CSS + pages.joinToString(""), true)
    }

    /** Document HTML complet (A4). */
    fun html(ctx: Context, d0: JSONObject): String {
        val d = fitted(d0)
        val type = d.s("type"); val rtl = isRtl(d)
        val task = Store.byId("tasks", d.s("taskId")) ?: JSONObject()
        val p = Store.profil()
        val nomInsp = p.s("nomSignature").ifEmpty { p.s("nom") }
        val sb = StringBuilder()
        sb.append(header(ctx, rtl))
        when (type) {
            "presence" -> {
                val hm = task.s("heureDebut").ifEmpty { task.s("heure") }; val heure = if (hm.isEmpty()) "" else heureAr(hm)
                sb.append("<h1>لائحة الحضور</h1><div class=\"meta\"><div><b>الموضوع :</b> ${h(d.s("objet"))}</div><div><b>المكان :</b> ${h(d.s("lieu"))}</div><div><b>التاريخ :</b> ${h(dateAr(d.s("date")))}" +
                    (if (heure.isEmpty()) "" else " — <b>الساعة :</b> ${h(heure)}") + "</div></div>")
                val rows = d.arr("participants").mapIndexed { i, r -> listOf((i + 1).toString(), r.s("nom"), r.s("ppr"), r.s("etablissement"), "") }
                sb.append(table(listOf("ر.ت", "الاسم الكامل", "رقم التأجير", "المؤسسة", "التوقيع"), rows, listOf(6, 30, 14, 30, 20)))
                sb.append("<p class=\"small\">عدد المدعوين : ${rows.size} — عدد الحاضرين : ........</p>")
                sb.append(signature(ctx, true, "مفتش(ة) المادة"))
            }
            "compte_rendu" -> {
                sb.append("<h1>محضر اجتماع</h1><div class=\"meta\"><div><b>المكان :</b> ${h(d.s("lieu"))}</div><div><b>التاريخ :</b> ${h(dateAr(d.s("date")))}</div><div><b>الحاضرون :</b> ${h(d.s("presents"))}</div>" +
                    (if (d.s("absents").isNotEmpty()) "<div><b>المتغيبون :</b> ${h(d.s("absents"))}</div>" else "") + "</div>")
                sb.append("<h2>جدول الأعمال</h2>").append(para(d.s("ordreJour"))).append("<h2>النقط التي تمت مناقشتها</h2>").append(para(d.s("pointsDiscutes")))
                    .append("<h2>القرارات المتخذة</h2>").append(para(d.s("decisions")))
                val a = d.arr("actions"); if (a.isNotEmpty()) sb.append("<h2>خطة العمل</h2>").append(table(listOf("الإجراء", "المسؤول", "الأجل"), a.map { listOf(it.s("action"), it.s("responsable"), fmtDate(it.s("echeance"))) }))
                sb.append(faitA(true, d.s("date")))
                sb.append("<table style=\"width:100%;margin-top:8mm\"><tr><td style=\"text-align:center\"><b>رئيس(ة) الجلسة</b></td><td style=\"text-align:center\"><b>كاتب(ة) الجلسة</b></td></tr></table>")
            }
            "observation" -> {
                sb.append("<h1>Grille d'observation de séance</h1><div class=\"meta\"><div><b>Enseignant(e) :</b> ${h(d.s("enseignantNom"))}</div><div><b>Établissement :</b> ${h(taskEtabName(task))}</div>" +
                    "<div><b>Classe :</b> ${h(d.s("classe"))} &nbsp; <b>Matière :</b> ${h(d.s("matiere"))} &nbsp; <b>Durée :</b> ${h(d.s("duree"))}</div><div><b>Date :</b> ${h(fmtDate(d.s("date")))}</div></div>")
                sb.append(table(listOf("Critère", "Appréciation", "Commentaire"), d.arr("criteres").map { listOf(it.s("nom"), it.s("note"), it.s("commentaire")) }, listOf(35, 20, 45)))
                sb.append("<p class=\"small\">Échelle d'appréciation : ${h(Ref.NOTE_SCALE.joinToString(" – "))}</p>")
                sb.append("<h2>Points forts</h2>").append(para(d.s("pointsForts"))).append("<h2>Axes d'amélioration</h2>").append(para(d.s("axesAmelioration"))).append("<h2>Synthèse</h2>").append(para(d.s("synthese")))
                sb.append(faitA(false, d.s("date")))
                sb.append("<table style=\"width:100%;margin-top:8mm\"><tr><td><b>Signature de l'inspecteur(trice)</b></td><td style=\"text-align:right\"><b>Signature de l'enseignant(e)</b></td></tr></table>")
            }
            "rapport" -> {
                sb.append("<h1>Rapport de synthèse</h1><div class=\"meta\"><div><b>Objet :</b> ${h(task.s("titre"))}</div><div><b>Établissement :</b> ${h(taskEtabName(task))}</div><div><b>Date :</b> ${h(fmtDate(d.s("date")))}</div></div>")
                sb.append(para(d.s("texte"))).append(faitA(false, d.s("date"))).append(signature(ctx, false, nomInsp.ifEmpty { "L'inspecteur(trice)" }))
            }
            "rapport_inspection" -> {
                sb.append("<h1>RAPPORT D'INSPECTION</h1>")
                sb.append("<table class=\"t\"><tr><td><b>Nom et prénom :</b> ${h(listOf(d.s("civilite"), d.s("enseignantNom")).filter { it.isNotEmpty() }.joinToString(" "))}</td><td><b>PPR :</b> ${h(d.s("ppr"))}</td></tr>" +
                    "<tr><td><b>Établissement :</b> ${h(d.s("lieu"))}</td><td><b>Localité :</b> ${h(d.s("localite"))}</td></tr>" +
                    "<tr><td><b>Classe :</b> ${h(d.s("classe"))}</td><td><b>Manuel :</b> ${h(d.s("manuel"))}</td></tr>" +
                    "<tr><td><b>Cadre :</b> ${h(d.s("cadre"))}</td><td><b>Nationalité :</b> ${h(d.s("nationalite"))}</td></tr>" +
                    "<tr><td><b>Précédente inspection :</b> ${h(d.s("precInspection"))} &nbsp; <b>Note :</b> ${h(d.s("precNote"))}</td><td><b>Par :</b> ${h(d.s("par"))}</td></tr>" +
                    "<tr><td><b>Date de l'inspection :</b> ${h(fmtDate(d.s("date")))}</td><td><b>Note attribuée :</b> ${h(noteTxt(d.s("note")))}</td></tr></table>")
                if (d.s("texte").isNotBlank()) sb.append(para(d.s("texte")))
                if (d.s("constats").isNotBlank()) sb.append("<h2>Constats</h2>").append(para(d.s("constats")))
                if (d.s("recommandations").isNotBlank()) sb.append("<h2>Recommandations</h2>").append(para(d.s("recommandations")))
                sb.append("<p style=\"margin-top:6mm\">Rapport établi par : <b>${h(d.s("redacteur").ifEmpty { nomInsp })}</b>, le ${h(fmtDate(d.s("date")))}</p>")
                sb.append(signature(ctx, false, "L'inspecteur(trice)"))
                sb.append("<p style=\"margin-top:8mm;font-size:10pt\">Copies : M. le directeur provincial — M. le chef d'établissement — L'intéressé(e)</p>")
            }
            "attestation" -> {
                sb.append("<div class=\"box\" style=\"margin:8mm 30mm\">شهادة حضور</div>")
                val txt = d.s("texteLibre").ifBlank {
                    "يشهد مفتش مادة " + p.s("matiereAr").ifEmpty { "اللغة الفرنسية" } + " " + nomInsp + " أن السيد(ة) " + d.s("beneficiaireNom") + "، " + d.s("fonction") +
                        "، قد حضر(ت) " + d.s("objet") + (if (d.s("lieu").isNotEmpty()) " ب" + d.s("lieu") else "") + " يوم " + dateAr(d.s("date")) + ".\nسلمت هذه الشهادة للمعني(ة) بالأمر بطلب منه(ا) للإدلاء بها عند الحاجة."
                }
                sb.append("<div class=\"att\">").append(para(txt)).append("</div>").append(faitA(true, d.s("date"))).append(signature(ctx, true, "مفتش(ة) المادة"))
            }
            "lettre_information", "demande_voiture" -> {
                val corps = if (type == "demande_voiture") d.s("corpsLibre").ifBlank {
                    "يشرفني أن ألتمس منكم التفضل بوضع سيارة المصلحة رهن إشارتي يوم " + dateAr(d.s("date")) + (if (d.s("heureDepart").isNotEmpty()) " ابتداء من الساعة " + d.s("heureDepart") else "") +
                        (if (d.s("heureRetour").isNotEmpty()) " إلى غاية الساعة " + d.s("heureRetour") else "") + "، وذلك قصد القيام بمهمة تربوية" + (if (d.s("destination").isNotBlank()) " ب" + d.s("destination") else "") + "."
                } else d.s("corps")
                val mat = p.s("matiereAr").ifEmpty { "اللغة الفرنسية" }
                sb.append(senderBlock(listOf("من السيد : " + p.s("nomAr").ifEmpty { nomInsp }, "مفتش تربوي لمادة $mat"), d.s("date")))
                sb.append("<p class=\"b\" style=\"text-align:center;font-size:15pt;margin-top:5mm\">إلى السيد ${h(d.s("destinataire"))}</p>")
                sb.append("<p class=\"b\" style=\"text-align:center;font-size:14pt;margin:5mm 0\">الموضوع : ${h(d.s("objet"))}</p>")
                sb.append("<p class=\"b\">سلام تام بوجود مولانا الإمام،</p>").append(para(if (corps.trim().startsWith("وبعد")) corps else "وبعد، $corps"))
                val inv = d.arr("invites")
                if (type == "lettre_information" && inv.isNotEmpty()) sb.append("<h2>الأساتذة المدعوون</h2>").append(table(listOf("الاسم الكامل", "رقم التأجير", "المؤسسة"),
                    inv.map { val e = Store.byId("enseignants", it.s("enseignantId")); listOf(e?.s("nomAr")?.ifEmpty { e.s("nom") } ?: it.s("nom"), it.s("ppr").ifEmpty { e?.s("ppr") ?: "" }, etabName(e?.s("etablissementId")).ifEmpty { it.s("etablissementNom") }) }))
                if (type == "lettre_information" && Ref.type(task) == "titularisation") {
                    val rows = tituSession(task).mapIndexed { i, x ->
                        listOf("${i + 1}", tEtabAr(x.s("etablissementId"), taskEtabName(x)), tNomAr(x.s("enseignantId"), taskEnsName(x)), Store.byId("enseignants", x.s("enseignantId"))?.s("ppr") ?: "",
                            dateAr(x.s("echeance")), heureAr(x.s("heureDebut").ifEmpty { x.s("heure") }),
                            x.arr("jury").filter { it.s("nom").isNotBlank() }.joinToString("\n") { tNomAr(it.s("enseignantId"), it.s("nom")) })
                    }
                    sb.append("<h2>جدولة مقابلات الترسيم</h2>").append(table(listOf("ر.ت", "المؤسسة", "الأستاذ(ة) المقترح(ة) للترسيم", "رقم التأجير", "التاريخ", "التوقيت", "أعضاء اللجنة"), rows, listOf(6, 18, 17, 11, 17, 10, 21)))
                }
                sb.append("<p class=\"b\" style=\"text-align:center;margin-top:5mm\">والسلام</p>")
                sb.append(signature(ctx, true, "مفتش مادة $mat"))
            }
            "bordereau" -> {
                sb.append(senderBlock(listOf("من السيد : " + p.s("nomAr").ifEmpty { nomInsp }, "مفتش مادة : " + p.s("matiereAr").ifEmpty { "اللغة الفرنسية" }), d.s("date")))
                sb.append("<p style=\"text-align:center\">إلى السيد : ${h(d.s("destinataire"))}</p>")
                if (d.s("reference").isNotEmpty()) sb.append("<p style=\"text-align:center\">المرجع : ${h(d.s("reference"))}</p>")
                sb.append("<h1>ورقة إرسال</h1>")
                sb.append(table(listOf("ر.ت", "بيان الوثائق", "العدد", "ملاحظات"), d.arr("pieces").mapIndexed { i, x -> listOf("${i + 1}", x.s("designation"), x.s("nombre"), x.s("observation")) }, listOf(7, 45, 12, 36)))
                if (d.s("observations").isNotBlank()) sb.append(para(d.s("observations")))
                val fs = task.arr("feuilles")
                if (Ref.type(task) == "validation_ts" && fs.isNotEmpty()) {
                    val et = Store.byId("etablissements", task.s("etablissementId"))
                    val etAr = et?.s("nomAr")?.ifBlank { null } ?: taskEtabName(task)
                    val g = fs.sortedBy { norm(it.s("nom")) }.groupBy { it.s("statut").ifEmpty { "en_attente" } }
                    val ok = g["validee"].orEmpty(); val non = g["non_validee"].orEmpty(); val att = g["en_attente"].orEmpty()
                    sb.append("<h2>جداول الحصص — المؤسسة : ${h(etAr)}</h2>")
                    sb.append("<p class=\"tsum\">عدد الجداول : ${fs.size} — مصادق عليها : ${ok.size} — غير مصادق عليها : ${non.size}" + (if (att.isNotEmpty()) " — في الانتظار : ${att.size}" else "") + "</p>")
                    fun nom(f: JSONObject) = ensNomAr(f.s("enseignantId"), f.s("nom"))
                    if (ok.isNotEmpty()) sb.append("<h2>لائحة جداول الحصص المصادق عليها</h2>").append(table(listOf("ر.ت", "الاسم الكامل", "رقم التأجير"), ok.mapIndexed { i, f -> listOf("${i + 1}", nom(f), f.s("ppr")) }, listOf(8, 60, 32)))
                    if (non.isNotEmpty()) sb.append("<h2>جداول الحصص غير المصادق عليها والملاحظات</h2>")
                        .append(table(listOf("ر.ت", "الاسم الكامل", "رقم التأجير", "الملاحظات"), non.mapIndexed { i, f -> listOf("${i + 1}", nom(f), f.s("ppr"), ControleTS.arabe(f.s("observation")).first) }, listOf(7, 25, 14, 54)))
                }
                sb.append(faitA(true, d.s("date"))).append(signature(ctx, true, "التوقيع"))
            }
            "rapport_formation" -> {
                sb.append("<div class=\"box\">النموذج رقم 4 : تقرير تركيبي حول دورة تكوينية</div>")
                fun r(l: String, v: String, l2: String? = null, v2: String? = null) = if (l2 == null) "<tr><td class=\"lbl\">${h(l)}</td><td colspan=\"3\">${para(v)}</td></tr>"
                    else "<tr><td class=\"lbl\">${h(l)}</td><td>${h(v)}</td><td class=\"lbl\">${h(l2)}</td><td>${h(v2 ?: "")}</td></tr>"
                sb.append("<table class=\"t\">").append(r("التاريخ", dateAr(d.s("date")), "المكان", d.s("lieu"))).append(r("الموضوع", d.s("objet")))
                    .append(r("الجهة المنظمة", d.s("organisateur"), "المكون(ون)", d.s("formateurs"))).append(r("الفئة المستفيدة", d.s("cible"), "العدد", d.s("nombre")))
                    .append(r("الأهداف العامة والخاصة", d.s("objectifs"))).append(r("المحاور", d.s("axes"))).append(r("الخلاصات", d.s("conclusions")))
                    .append("<tr><td class=\"lbl\" rowspan=\"2\">معدلات التقييم(*)</td><td class=\"b\" style=\"text-align:center\">التكوين</td><td class=\"b\" style=\"text-align:center\">المنهجية</td><td class=\"b\" style=\"text-align:center\">التقييم العام</td></tr>")
                    .append("<tr><td style=\"text-align:center\">${h(d.s("evalFormation"))}</td><td style=\"text-align:center\">${h(d.s("evalMethodologie"))}</td><td style=\"text-align:center\">${h(d.s("evalGenerale"))}</td></tr>")
                    .append(r("التوصيات والاقتراحات", d.s("recommandations"))).append("</table>")
                sb.append("<p style=\"font-size:9.5pt\">(*) معدلات التقييم المستخلصة من استمارات تقييم المستفيدين.</p>")
                sb.append(faitA(true, d.s("date"))).append(signature(ctx, true, "المفتش(ة) التربوي(ة) : " + p.s("nomAr").ifEmpty { nomInsp }))
            }
            "plan_action" -> {
                sb.append("<h1>خطة العمل</h1><div class=\"meta\"><div><b>الموضوع :</b> ${h(d.s("objet"))}</div><div><b>المكان :</b> ${h(d.s("lieu"))}</div></div>")
                sb.append("<h2>السياق</h2>").append(para(d.s("contexte"))).append("<h2>الأهداف</h2>").append(para(d.s("objectifs")))
                sb.append(table(listOf("الإجراء", "المسؤول", "الأجل"), d.arr("actions").map { listOf(it.s("action"), it.s("responsable"), fmtDate(it.s("echeance"))) }))
            }
            "custom" -> sb.append(CustomTpl.render(ctx, d, task))
            else -> sb.append("<h1>${h(label(d))}</h1>")
        }
        if (type != "custom") {
            val vals = d.optJSONObject("aiValues") ?: JSONObject()
            val extra = d.arr("aiZones").filter { vals.s(it.s("id")).isNotBlank() }.joinToString("") { z -> "<h2>" + h(z.s("label")) + "</h2>" + para(vals.s(z.s("id"))) }
            if (extra.isNotEmpty()) { val i = sb.lastIndexOf("<div class=\"sig\""); if (i >= 0) sb.insert(i, extra) else sb.append(extra) }
        }
        return page(sb.toString(), rtl)
    }
}

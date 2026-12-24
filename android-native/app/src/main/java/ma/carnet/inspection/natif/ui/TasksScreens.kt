@file:OptIn(ExperimentalMaterial3Api::class)

package ma.carnet.inspection.natif.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ma.carnet.inspection.natif.data.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

fun statutColor(st: String): Color = when (st) {
    "a_planifier" -> Color(0xFF8A8F98); "planifiee" -> Color(0xFF2A6FB0); "realisee" -> Brand
    "rapport" -> Color(0xFF7A5BB5); else -> Color(0xFF4F6B3A)
}

fun isLate(t: JSONObject): Boolean {
    val d = parseDate(t.s("echeance")) ?: return false
    return d.isBefore(LocalDate.now()) && Ref.statut(t) !in Ref.DONE
}

@Composable
fun TaskCard(t: JSONObject, sel: Sel? = null) {
    val st = Ref.statut(t)
    val body: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MarqueeText(t.s("titre").ifEmpty { autoTaskTitle(t) }, fontWeight = FontWeight.SemiBold)
                Row(Modifier.padding(top = 4.dp).horizontalScrollRow()) {
                    Tag(taskTypeLabel(t), Brand)
                    Tag(Ref.WORKFLOW[st] ?: "", statutColor(st))
                    if (isLate(t)) Tag("En retard", Danger)
                }
                val sub = listOf(
                    t.s("echeance").let { if (it.isEmpty()) "" else fmtDate(it) + taskTime(t).let { h -> if (h.isEmpty()) "" else " à $h" } },
                    if (Ref.type(t) in Ref.GROUP) t.arr("invites").size.let { if (it == 0) "" else "$it participant(e)(s)" } else taskEnsName(t),
                    taskEtabShort(t).ifEmpty { t.s("lieu") }
                ).filter { it.isNotEmpty() }.joinToString(" · ")
                if (sub.isNotEmpty()) MarqueeText(sub, Modifier.padding(top = 2.dp), color = InkFaint, fontSize = 12.5.sp)
            }
            Icon(Icons.Default.KeyboardArrowRight, null, tint = InkFaint)
        }
    }
    if (sel != null) SelCard(t.s("id"), sel, { Nav.push(Scr.TaskDetail(t.s("id"))) }, body)
    else CardBox(onClick = { Nav.push(Scr.TaskDetail(t.s("id"))) }, content = body)
}

// ---------------- Accueil ----------------
@Composable
fun HomeScreen() {
    val v by Store.version
    val p = remember(v) { Store.profil() }
    val tasks = remember(v) { Store.tasks() }
    val ens = remember(v) { Store.enseignants() }
    val etabs = remember(v) { Store.etabs() }
    val today = LocalDate.now()
    val upcoming = tasks.filter { val d = parseDate(it.s("echeance")); d != null && !d.isBefore(today) && !d.isAfter(today.plusDays(14)) && Ref.statut(it) !in Ref.DONE }
        .sortedBy { it.s("echeance") + taskTime(it) }
    val late = tasks.filter { isLate(it) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // bandeau coloré : la photo de profil occupe toute la hauteur du rectangle, à droite, fondue dans la couleur
        Box(Modifier.fillMaxWidth().background(Brand)) {
            // photo étirée sur toute la largeur, en arrière-plan ; voile dégradé pour la lisibilité du texte
            HeroAvatar(Modifier.matchParentSize()) { Nav.push(Scr.Settings("profil")) }
            Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 190.dp).padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 18.dp), verticalAlignment = Alignment.Top) {
                LocalDrawer.current?.let { open -> IconButton(onClick = open, modifier = Modifier.padding(end = 4.dp)) { Icon(Icons.Default.Menu, "Menu", tint = OnBrand) } }
                Column(Modifier.weight(1f)) {
                    Text("Carnet d'Inspection", color = OnBrand.copy(alpha = 0.9f), fontSize = 13.sp, style = HeroShadow, modifier = Modifier.padding(top = 12.dp))
                    Text("Bonjour" + p.s("nomSignature").ifEmpty { p.s("nom") }.ifEmpty { GoogleAccount.name(LocalContext.current) }.let { if (it.isEmpty()) "" else ", $it" },
                        color = OnBrand, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, style = HeroShadow)
                    Text(fmtLong(today.toString()).replaceFirstChar { it.uppercase() }, color = OnBrand.copy(alpha = 0.95f), fontSize = 14.sp, style = HeroShadow)
                    Row {
                        IconButton(onClick = { Nav.push(Scr.Search) }) { Icon(Icons.Default.Search, "Rechercher", tint = OnBrand) }
                        IconButton(onClick = { Nav.push(Scr.Help("accueil")) }) { Icon(Icons.Default.Info, "Aide", tint = OnBrand) }
                        IconButton(onClick = { SyncHolder.fn(true) }) { Icon(Icons.Default.Refresh, "Synchroniser", tint = OnBrand) }
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 14.dp)) {
            Row(Modifier.padding(top = 10.dp)) { ZoneFilterBar() }
            SyncStatusLine(SyncHolder.fn)
            if (Store.isEmpty()) {
                CardBox {
                    Text("Bienvenue !", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Importez votre sauvegarde du carnet web (fichier sauvegarde-donnees.json dans votre Google Drive) pour retrouver toutes vos données.", fontSize = 13.5.sp, modifier = Modifier.padding(vertical = 6.dp))
                    Button(onClick = { Nav.push(Scr.Data) }) { BtnText("Importer mes données", maxLines = 1, softWrap = false) }
                }
            }
            val ctx = LocalContext.current
            val hb by HomeBlocks.version
            val blocks = remember(hb) { HomeBlocks.list(ctx) }
            blocks.forEach { blk ->
                when (blk) {
                    "meteo" -> WeatherBlock()
                    "semaine" -> WeekTasksBlock(tasks)
                    "contacts" -> ContactsBlock(ens)
                    "kpi" -> {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Tâches", tasks.size.toString(), Modifier.weight(1f)) { Nav.root("taches", "toutes") }
                    Kpi("En retard", late.size.toString(), Modifier.weight(1f), if (late.isNotEmpty()) Danger else Brand) { Nav.root("taches", "retard") }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kpi("Enseignants", ens.size.toString(), Modifier.weight(1f)) { Nav.root("ens", "liste") }
                    Kpi("Établissements", etabs.size.toString(), Modifier.weight(1f)) { Nav.root("etab", "liste") }
                }
                    }
                    "avenir" -> {
                        SectionTitle("À venir (14 jours)")
                        if (upcoming.isEmpty()) EmptyState("Aucune tâche prévue dans les 14 prochains jours.")
                        upcoming.take(8).forEach { TaskCard(it) }
                    }
                    "retard" -> if (late.isNotEmpty()) { SectionTitle("En retard"); late.sortedBy { it.s("echeance") }.take(5).forEach { TaskCard(it) } }
                    "etabs" -> if (etabs.isNotEmpty()) {
                        SectionTitle("Établissements")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(etabs.sortedBy { norm(it.s("nom")) }, key = { it.s("id") }) { e ->
                                val n = ens.count { it.s("etablissementId") == e.s("id") }
                                MiniCard(e.s("nom"), "$n enseignant(s)") { Nav.push(Scr.EtabDetail(e.s("id"))) }
                            }
                        }
                    }
                    "ens" -> if (ens.isNotEmpty()) {
                        SectionTitle("Enseignant(e)s")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(ens.sortedBy { norm(it.s("nom")) }, key = { it.s("id") }) { e ->
                                MiniCard(e.s("nom"), etabName(e.s("etablissementId")), if (e.s("genre") == "F") FemColor else if (e.s("genre") == "H") HomColor else Brand) { Nav.push(Scr.EnsDetail(e.s("id"))) }
                            }
                        }
                    }
                }
            }
            OutlinedButton(onClick = { Nav.root("accueil", "perso") }, modifier = Modifier.padding(top = 16.dp).align(Alignment.CenterHorizontally)) { BtnText("Personnaliser l'accueil") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun Kpi(label: String, value: String, modifier: Modifier, color: Color = Brand, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier.height(92.dp), colors = CardDefaults.cardColors(containerColor = Surface), elevation = CardDefaults.cardElevation(1.dp)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.Center) {
            MarqueeText(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = color)
            MarqueeText(label, color = InkFaint, fontSize = 12.5.sp)
        }
    }
}

@Composable
fun MiniCard(title: String, sub: String, color: Color = Brand, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.width(158.dp).height(150.dp), colors = CardDefaults.cardColors(containerColor = Surface), elevation = CardDefaults.cardElevation(1.dp)) {
        Column(Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Avatar(title, color, 46)
            MarqueeText(title, Modifier.padding(top = 8.dp), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, center = true)
            MarqueeText(sub, Modifier.padding(top = 2.dp), color = InkFaint, fontSize = 11.5.sp, center = true)
        }
    }
}

// ---------------- Liste des tâches ----------------
@Composable
fun TasksScreen(preset: String = "") {
    val v by Store.version
    var q by remember { mutableStateOf("") }
    var st by remember(preset) { mutableStateOf(if (preset == "late") "late" else "") }
    val upcomingOnly = preset == "upcoming"
    val today0 = LocalDate.now()
    var ty by remember { mutableStateOf("") }
    val all = remember(v) { Store.tasks() }
    val nq = norm(q)
    val list = all.filter { t ->
        (st.isEmpty() || (st == "late" && isLate(t)) || Ref.statut(t) == st) &&
        (!upcomingOnly || (parseDate(t.s("echeance"))?.let { !it.isBefore(today0) } == true && Ref.statut(t) !in Ref.DONE)) &&
        (ty.isEmpty() || Ref.type(t) == ty) &&
        (nq.isEmpty() || norm(listOf(t.s("titre"), taskEnsName(t), taskEtabName(t), t.s("lieu")).joinToString(" ")).contains(nq))
    }.let { l -> if (upcomingOnly) l.sortedBy { it.s("echeance") + taskTime(it) } else l.sortedWith(compareByDescending<JSONObject> { it.s("echeance") }) }
    val sel = rememberSel()
    var askDel by remember { mutableStateOf(false) }
    var editSel by remember { mutableStateOf(false) }
    ScreenScaffold(selTitle(sel, when (preset) { "upcoming" -> "Tâches à venir"; "late" -> "Tâches en retard"; else -> "Toutes les tâches" }), if (sel.on) ({ sel.clear() }) else null, actions = {
        SelActions(sel, list.map { it.s("id") }, { editSel = true }, { askDel = true })
    }, fab = {
        FloatingActionButton(onClick = { Nav.push(Scr.TaskEdit(null)) }, containerColor = Brand, contentColor = OnBrand) { Icon(Icons.Default.Add, "Nouvelle tâche") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 14.dp)) {
            item {
                Spacer(Modifier.height(8.dp)); ZoneFilterBar()
                SearchField(q, { q = it }, "Rechercher une tâche…")
                Spacer(Modifier.height(6.dp))
                ChipRow(Ref.WORKFLOW + mapOf("late" to "En retard"), st, { st = it }, "Toutes")
                ChipRow(Ref.TASK_TYPES, ty, { ty = it }, "Tous types")
                Text("${list.size} tâche(s)", color = InkFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
            if (list.isEmpty()) item { EmptyState("Aucune tâche.") }
            items(list, key = { it.s("id") }) { TaskCard(it, sel) }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    if (askDel) BatchDeleteDialog(sel.ids.size, "tâches", onDismiss = { askDel = false }) { Store.deleteMany("tasks", sel.ids.toList()); sel.clear() }
    if (editSel) BatchEditDialog(sel.ids.size, taskBatchFields(), { editSel = false }) { f, vals -> applyBatch("tasks", sel.ids.toList(), f, vals); sel.clear() }
}

// ---------------- Fiche d'une tâche ----------------
@Composable
fun TaskDetailScreen(id: String) {
    val v by Store.version
    val t = remember(v, id) { Store.byId("tasks", id) }
    var askDelete by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    if (t == null) { ScreenScaffold("Tâche", { Nav.pop() }) { EmptyState("Tâche introuvable.") }; return }
    val st = Ref.statut(t)
    ScreenScaffold(t.s("titre").ifEmpty { autoTaskTitle(t) }, { Nav.pop() }, actions = {
        IconButton(onClick = { Nav.push(Scr.TaskEdit(id)) }) { Icon(Icons.Default.Edit, "Modifier") }
        IconButton(onClick = { askDelete = true }) { Icon(Icons.Default.Delete, "Supprimer") }
        HelpButton("tache")
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(14.dp)) {
            Row { Tag(taskTypeLabel(t), Brand); Tag(Ref.WORKFLOW[st] ?: "", statutColor(st)); if (isLate(t)) Tag("En retard", Danger) }
            CardBox {
                InfoRow("Date", if (t.s("echeance").isEmpty()) "" else fmtLong(t.s("echeance")))
                InfoRow("Horaire", listOf(taskTime(t), t.s("heureFin")).filter { it.isNotEmpty() }.joinToString(" – "))
                InfoRow("Lieu", t.s("lieu"))
                val etabsT = taskEtabList(t)
                if (etabsT.size < 2) InfoRow(if (Ref.type(t) == "audit") "Établissement concerné" else "Établissement", etabsT.firstOrNull()?.nom ?: "")
                InfoRow(when (Ref.type(t)) { "cours_experimental" -> "Présente la leçon"; "titularisation" -> "À titulariser"; else -> "Enseignant(e)" }, taskEnsName(t))
                InfoRow("Priorité", Ref.PRIORITES[t.s("priorite")] ?: "")
                if (t.s("noteGlobale").isNotEmpty()) InfoRow("Appréciation", t.s("noteGlobale"))
                if (t.s("lienConnexion").isNotEmpty()) TextButton(onClick = { openUri(ctx, t.s("lienConnexion")) }) { BtnText(if (Ref.type(t) == "formation") "Rejoindre la formation" else "Rejoindre la réunion", maxLines = 1, softWrap = false) }
            }
            val etabsL = taskEtabList(t)
            if (etabsL.size > 1) {
                SectionTitle("Établissements concernés (${etabsL.size})")
                CardBox { etabsL.forEach { x ->
                    Text("• " + x.nom, fontSize = 13.5.sp, color = if (x.id.isEmpty()) Ink else Brand,
                        modifier = Modifier.fillMaxWidth().clickable(enabled = x.id.isNotEmpty()) { Nav.push(Scr.EtabDetail(x.id)) }.padding(vertical = 5.dp))
                } }
            }
            val ens = Store.byId("enseignants", t.s("enseignantId"))
            if (ens != null) {
                CardBox(onClick = { Nav.push(Scr.EnsDetail(ens.s("id"))) }) {
                    Text(ens.s("nom"), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOf(ens.s("cadre"), ens.s("ppr").let { if (it.isEmpty()) "" else "PPR $it" }).filter { it.isNotEmpty() }.joinToString(" · "), color = InkFaint, fontSize = 12.5.sp)
                    ContactButtons(ens.s("telephone"), ens.s("nom"), ens.s("email"))
                }
            }
            val et = Store.byId("etablissements", t.s("etablissementId"))
            if (et != null && (et.s("directeurTel").isNotEmpty() || et.s("telephone").isNotEmpty())) {
                CardBox(onClick = { Nav.push(Scr.EtabDetail(et.s("id"))) }) {
                    Text(et.s("nom"), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (et.s("directeur").isNotEmpty()) Text("Directeur(trice) : " + et.s("directeur"), color = InkFaint, fontSize = 12.5.sp)
                    ContactButtons(et.s("directeurTel").ifEmpty { et.s("telephone") }, et.s("directeur"))
                }
            }
            SectionTitle("Suivi")
            Row(Modifier.fillMaxWidth().horizontalScrollRow(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Ref.WORKFLOW.forEach { (k, l) ->
                    FilterChip(selected = st == k, onClick = {
                        val n = JSONObject(t.toString()); n.put("statut", k); Store.upsert("tasks", n)
                    }, label = { Text(l) })
                }
            }
            if (t.s("description").isNotEmpty()) { SectionTitle("Notes"); CardBox { Text(t.s("description"), fontSize = 14.sp) } }
            val inv = t.arr("invites").sortedWith(compareBy({ norm(it.s("etablissementNom")) }, { norm(it.s("nom")) }))
            if (inv.isNotEmpty()) {
                SectionTitle(peopleLabel(Ref.type(t)) + " (${inv.size})")
                CardBox { inv.forEach { i ->
                    Column(Modifier.fillMaxWidth().clickable(enabled = Store.byId("enseignants", i.s("enseignantId")) != null) { Nav.push(Scr.EnsDetail(i.s("enseignantId"))) }.padding(vertical = 3.dp)) {
                        Text("• " + i.s("nom") + i.s("ppr").let { if (it.isEmpty()) "" else "  (PPR $it)" }, fontSize = 13.5.sp)
                        if (i.s("etablissementNom").isNotEmpty()) Text(i.s("etablissementNom"), color = InkFaint, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp))
                    }
                } }
            }
            if (Ref.type(t) in Ref.TEAMS) TeamsSummary(t)
            if (Ref.type(t) == "validation_ts") TsSection(t)
            if (Ref.type(t) == "titularisation") {
                SectionTitle("Jury et résultat")
                CardBox {
                    val jury = t.arr("jury").filter { it.s("nom").isNotBlank() }
                    if (jury.isEmpty()) Text("Membres du jury non renseignés (Modifier ▸ Membre 1 / 2 du jury).", color = InkFaint, fontSize = 13.sp)
                    jury.forEach { m ->
                        Column(Modifier.fillMaxWidth().clickable(enabled = m.s("enseignantId").isNotEmpty()) { Nav.push(Scr.EnsDetail(m.s("enseignantId"))) }.padding(vertical = 3.dp)) {
                            Text("• " + m.s("nom"), fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                            if (m.s("qualite").isNotEmpty()) Text(m.s("qualite"), color = InkFaint, fontSize = 12.sp)
                        }
                    }
                    InfoRow("Note", t.s("noteTitularisation").let { if (it.isEmpty()) "" else "$it / 20" })
                    InfoRow("Décision", Ref.TITU_DECISIONS[t.s("decision")] ?: "")
                    InfoRow("Classe observée", t.s("classe"))
                }
                val sess = Docs.tituSession(t)
                val ctxP = LocalContext.current
                Text("Session ${Docs.tituSessionLabel(sess)} — ${sess.size} candidat(e)(s)", color = InkFaint, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
                OutlinedButton(onClick = { showHtml("Planification de la session de titularisation", Docs.planningTitularisationHtml(ctxP, sess, t.s("echeance").take(4))) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Planification de la session — جدولة", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = { showHtml("Récapitulatif de la session de titularisation", Docs.recapTitularisationHtml(ctxP, sess), true) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Récapitulatif de la session (notes, décisions)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = { showHtml("Convocation titularisation " + taskEnsName(t), Docs.convocationCandidatHtml(ctxP, t)) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Convocation du candidat — استدعاء", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (t.arr("jury").any { it.s("nom").isNotBlank() })
                    OutlinedButton(onClick = { showHtml("Convocations jury " + taskEnsName(t), Docs.convocationsJuryHtml(ctxP, t)) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Convocations des membres du jury — تكليف بمهمة", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
            }
            TaskDocsSection(t)
            AttachmentsSection("tasks", id)
            HistorySection(id)
            Spacer(Modifier.height(40.dp))
        }
    }
    if (askDelete) ConfirmDialog("Supprimer la tâche ?", "Cette tâche sera supprimée sur cet appareil (et sur le carnet web au prochain échange de données).",
        onDismiss = { askDelete = false }) { Store.delete("tasks", id); Nav.pop() }
}

/** Intitulé de la liste des personnes selon le type de tâche. */
fun peopleLabel(ty: String): String = when (ty) { in Ref.GROUP -> "Participant(e)s"; "cours_experimental" -> "Enseignant(e)s qui assistent"; else -> "Invité(e)s" }

const val WEB_URL = "https://elarbiemail.github.io/carnet-inspection/"

@Composable
fun Modifier.horizontalScrollRow(): Modifier = this.then(Modifier.horizontalScroll(rememberScrollState()))

// ---------------- Formulaire de tâche ----------------
@Composable
fun TaskEditScreen(id: String?, etabId: String?, ensId: String?, type: String? = null) {
    val ctx = LocalContext.current
    val orig = remember(id) { id?.let { Store.byId("tasks", it) } }
    val t = remember(id) {
        val o = if (orig != null) JSONObject(orig.toString()) else JSONObject().apply {
            put("statut", "a_planifier"); put("priorite", "moyenne"); put("taskType", type?.takeIf { it in Ref.TASK_TYPES } ?: "inspection")
            put("echeance", LocalDate.now().toString()); put("invites", JSONArray()); put("attachments", JSONArray())
            if (!etabId.isNullOrEmpty()) { put("etablissementId", etabId); put("etablissementNom", etabName(etabId)) }
            if (!ensId.isNullOrEmpty()) {
                put("enseignantId", ensId); put("enseignantNom", ensName(ensId))
                val e = Store.byId("enseignants", ensId); if (e != null && e.s("etablissementId").isNotEmpty()) { put("etablissementId", e.s("etablissementId")); put("etablissementNom", etabName(e.s("etablissementId"))) }
            }
        }
        moveTeacherToInvites(o)
        mutableStateOf(o)
    }
    var tick by remember { mutableIntStateOf(0) }
    fun set(k: String, value: Any?) { t.value.put(k, value ?: JSONObject.NULL); tick++ }
    fun g(k: String): String { tick; return t.value.s(k) }
    var pickEtab by remember { mutableStateOf(false) }
    var pickEns by remember { mutableStateOf(false) }
    var pickInv by remember { mutableStateOf(false) }
    var pickJury by remember { mutableStateOf(-1) }
    DraftGuard("task:" + (id ?: "new"), t, tick, { tick++ }) { Nav.stack.any { it is Scr.TaskEdit && it.id == id } }

    ScreenScaffold(if (orig == null) "Nouvelle tâche" else "Modifier la tâche", { Nav.pop() }, actions = {
        TextButton(onClick = {
            val o = t.value
            val tyS = Ref.type(o)
            if ((tyS in Ref.SINGLE_ENS || tyS in Ref.ETAB_ONLY || tyS in Ref.TEAMS) && o.arr("invites").isNotEmpty()) o.put("invites", JSONArray())
            normalizeTask(o)
            refreshAutoTitle(o, orig)
            Store.upsert("tasks", o)
            // titularisation prononcée : l'enseignant(e) stagiaire devient titulaire
            val ensT = if (Ref.type(o) == "titularisation" && o.s("decision") == "admis") Store.byId("enseignants", o.s("enseignantId"))?.takeIf { it.s("statut") == "stagiaire" } else null
            if (ensT != null) {
                val n = JSONObject(ensT.toString()); n.put("statut", "titulaire"); n.put("dateTitularisation", o.s("echeance"))
                Store.upsert("enseignants", n)
                toast(ctx, "Tâche enregistrée — ${ensT.s("nom")} est désormais titulaire.")
            } else toast(ctx, "Tâche enregistrée.")
            Nav.replace(Scr.TaskDetail(o.s("id")))
        }) { BtnText("Enregistrer", color = OnBrand, fontWeight = FontWeight.Bold) }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(14.dp)) {
            val ty = Ref.type(t.value).also { tick }
            SelectField("Type de tâche", Ref.TASK_TYPES, ty, { set("taskType", it); set("sousType", ""); moveTeacherToInvites(t.value); tick++ })
            TextFieldRow("Titre (vide = automatique : ${autoTaskTitle(t.value)})", g("titre"), { set("titre", it) })
            DateField("Date", g("echeance"), { set("echeance", it) })
            Reminders.vacanceFor(g("echeance"))?.let { vac -> Text("Attention : cette date tombe pendant « ${vac.s("nom")} ».", color = Warn, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeField("Début", g("heureDebut").ifEmpty { g("heure") }, { set("heureDebut", it); set("heure", it) }, Modifier.weight(1f))
                TimeField("Fin", g("heureFin"), { set("heureFin", it) }, Modifier.weight(1f))
            }
            TextFieldRow("Lieu", g("lieu"), { set("lieu", it) })
            if (ty !in Ref.GROUP && ty !in Ref.TEAMS)
                PickField(when (ty) { in Ref.ETAB_ONLY -> "Établissement concerné"; "cours_experimental" -> "Établissement d'accueil"; else -> "Établissement" },
                    etabName(g("etablissementId")).ifEmpty { g("etablissementNom") }) { pickEtab = true }
            if (ty !in Ref.GROUP && ty !in Ref.TEAMS && ty !in Ref.ETAB_ONLY)
                PickField(when (ty) { "cours_experimental" -> "Enseignant(e) qui présente la leçon"; "titularisation" -> "Enseignant(e) à titulariser"; else -> "Enseignant(e)" }, g("enseignantNom").ifEmpty { ensName(g("enseignantId")) }) { pickEns = true }
            SelectField("Statut", Ref.WORKFLOW, Ref.statut(t.value).also { tick }, { set("statut", it) })
            SelectField("Priorité", Ref.PRIORITES, g("priorite").ifEmpty { "moyenne" }, { set("priorite", it) })
            if (ty == "inspection") SelectField("Appréciation globale", Ref.NOTE_SCALE.associateWith { it }, g("noteGlobale"), { set("noteGlobale", it) }, allowEmpty = true)
            if (ty == "titularisation") {
                SectionTitle("Jury et résultat")
                for (i in 0..1) {
                    val m = t.value.arr("jury").getOrNull(i).also { tick }
                    PickField("Membre ${i + 1} du jury", m?.s("nom") ?: "") { pickJury = i }
                    if (!m?.s("qualite").isNullOrEmpty()) Text(m!!.s("qualite"), color = InkFaint, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                }
                TextFieldRow("Note /20", g("noteTitularisation"), { set("noteTitularisation", it) })
                SelectField("Décision du jury", Ref.TITU_DECISIONS, g("decision"), { set("decision", it) }, allowEmpty = true)
                TextFieldRow("Classe observée", g("classe"), { set("classe", it) })
                if (g("decision") == "admis") Text("À l'enregistrement, la fiche de l'enseignant(e) passera au statut « Titulaire ».", color = InkFaint, fontSize = 12.sp)
            }
            if (ty == "formation") SelectField("Modalité", Ref.MODALITES, g("modalite").ifEmpty { "presentiel" }, { set("modalite", it) })
            if (ty == "reunion_distance" || (ty == "formation" && g("modalite") == "distance")) TextFieldRow("Lien de connexion", g("lienConnexion"), { set("lienConnexion", it) })
            TextFieldRow("Notes", g("description"), { set("description", it) }, multiline = true)
            if (ty == "formation") {
                SectionTitle("Session de formation")
                val fo = t.value.optJSONObject("formation") ?: JSONObject().also { t.value.put("formation", it) }
                listOf("sujet" to "الموضوع — Thème", "organisateur" to "الجهة المنظمة — Organisateur", "formateurs" to "المكون(ون) — Formateur(s)",
                    "cible" to "الفئة المستفيدة — Public", "nombre" to "العدد — Nombre").forEach { (k, l) -> TextFieldRow(l, fo.s(k).also { tick }, { fo.put(k, it); tick++ }) }
                listOf("objectifs" to "الأهداف — Objectifs (notes)", "axes" to "المحاور — Axes / programme", "deroulement" to "Déroulement / activités réalisées")
                    .forEach { (k, l) -> TextFieldRow(l, fo.s(k).also { tick }, { fo.put(k, it); tick++ }, multiline = true) }
            }
            if (ty in Ref.TEAMS) { TeamsEditor(t.value, tick) { tick++ }; SubtasksEditor(t.value, tick) { tick++ } }
            if (ty !in Ref.SINGLE_ENS && ty !in Ref.TEAMS && ty !in Ref.ETAB_ONLY) {
            SectionTitle(peopleLabel(ty) + " (${t.value.arr("invites").size.also { tick }})")
            CardBox {
                t.value.arr("invites").forEachIndexed { i, iv ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(iv.s("nom"), fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(iv.s("ppr"), iv.s("etablissementNom")).filter { it.isNotEmpty() }.joinToString(" · "), color = InkFaint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = {
                            val a = t.value.optJSONArray("invites") ?: JSONArray(); val n = JSONArray(); for (j in 0 until a.length()) if (j != i) n.put(a.opt(j)); t.value.put("invites", n); tick++
                        }) { Icon(Icons.Default.Delete, "Retirer", tint = Danger) }
                    }
                }
                OutlinedButton(onClick = { pickInv = true }) { Icon(Icons.Default.Person, null); Spacer(Modifier.width(6.dp)); Text(if (ty in Ref.GROUP) "Choisir les participant(e)s" else "Choisir les enseignant(e)s", maxLines = 1, softWrap = false) }
            }
            }
            if (ty in Ref.GROUP || ty in Ref.TEAMS || ty == "cours_experimental") {
                val le = taskEtabList(t.value).also { tick }
                SectionTitle("Établissements concernés (${le.size})")
                CardBox { Text(if (le.isEmpty()) (if (ty in Ref.TEAMS) "Selon les membres des équipes." else "Selon les participant(e)s choisi(e)s.") else le.joinToString("\n") { "• " + it.nom }, fontSize = 13.5.sp, color = if (le.isEmpty()) InkFaint else Ink) }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
    if (pickEtab) PickerDialog("Établissement", Store.etabs(), { it.s("nom") }, { zoneName(it.s("zoneId")) }, { pickEtab = false }) { e ->
        set("etablissementId", e?.s("id")); set("etablissementNom", e?.s("nom") ?: "")
        val ens = Store.byId("enseignants", g("enseignantId"))
        if (e != null && ens != null && ens.s("etablissementId") != e.s("id") && Ref.type(t.value) != "cours_experimental") { set("enseignantId", null); set("enseignantNom", "") }
        pickEtab = false
    }
    if (pickJury >= 0) {
        val i = pickJury
        val jury = t.value.arr("jury")
        // exclus : l'enseignant(e) concerné(e) et l'autre membre du jury
        val exclus = (listOf(g("enseignantId")) + jury.filterIndexed { k, _ -> k != i }.map { it.s("enseignantId") }).filter { it.isNotEmpty() }.toSet()
        PickerDialog("Membre ${i + 1} du jury", Store.enseignants().filter { it.s("id") !in exclus }, { it.s("nom") },
            { listOf(it.s("matiere"), etabName(it.s("etablissementId"))).filter { s -> s.isNotEmpty() }.joinToString(" · ") }, { pickJury = -1 }) { e ->
            val a = t.value.optJSONArray("jury") ?: JSONArray()
            val n = JSONArray(); for (k in 0 until maxOf(a.length(), i + 1)) n.put(a.optJSONObject(k) ?: JSONObject().put("nom", "").put("qualite", "").put("enseignantId", ""))
            n.put(i, if (e == null) JSONObject().put("nom", "").put("qualite", "").put("enseignantId", "") else {
                val et = etabName(e.s("etablissementId"))
                JSONObject().put("enseignantId", e.s("id")).put("nom", e.s("nom")).put("etablissementId", e.s("etablissementId")).put("etablissementNom", et)
                    .put("qualite", listOf("Professeur(e)" + (if (e.s("matiere").isEmpty()) "" else " de " + e.s("matiere")), et).filter { it.isNotEmpty() }.joinToString(" — "))
            })
            t.value.put("jury", n); tick++; pickJury = -1
        }
    }
    if (pickInv) {
        val cur = t.value.arr("invites").map { it.s("enseignantId") }.filter { it.isNotEmpty() }.toSet()
        val tyI = Ref.type(t.value)
        MultiTeacherPicker(initial = cur, etabId = if (tyI in Ref.MULTI_INV) "" else g("etablissementId"), onDismiss = { pickInv = false },
            exclude = if (tyI == "cours_experimental") setOf(g("enseignantId")) else emptySet()) { picked ->
            val old = t.value.arr("invites"); val keep = old.filter { it.s("enseignantId").isEmpty() }
            val n = JSONArray(); keep.forEach { n.put(it) }
            picked.forEach { e -> n.put(old.firstOrNull { it.s("enseignantId") == e.s("id") } ?: inviteOf(e)) }
            t.value.put("invites", n); tick++; pickInv = false
        }
    }
    if (pickEns) {
        val exp = Ref.type(t.value) == "cours_experimental"
        val et = if (exp) "" else g("etablissementId")
        val items = Store.enseignants().filter { et.isEmpty() || it.s("etablissementId") == et }
        PickerDialog("Enseignant(e)", items, { it.s("nom") }, { listOf(it.s("ppr"), etabName(it.s("etablissementId"))).filter { s -> s.isNotEmpty() }.joinToString(" · ") }, { pickEns = false }) { e ->
            set("enseignantId", e?.s("id")); set("enseignantNom", e?.s("nom") ?: "")
            if (e != null && e.s("etablissementId").isNotEmpty() && (!exp || g("etablissementId").isEmpty())) { set("etablissementId", e.s("etablissementId")); set("etablissementNom", etabName(e.s("etablissementId"))) }
            pickEns = false
        }
    }
}

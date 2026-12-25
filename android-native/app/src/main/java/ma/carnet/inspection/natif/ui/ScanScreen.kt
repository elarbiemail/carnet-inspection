package ma.carnet.inspection.natif.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ma.carnet.inspection.natif.data.*
import org.json.JSONObject

/** Scanner un tableau de service : depuis la tâche de validation, la fiche enseignant(e) ou la fiche établissement. */
@Composable
fun ScanScreen(ensId: String, etabId0: String, taskId: String) {
    val ctx = LocalContext.current; val act = remember(ctx) { var c: android.content.Context? = ctx; while (c is android.content.ContextWrapper && c !is Activity) c = c.baseContext; c as? Activity }; val scope = rememberCoroutineScope(); val clip = LocalClipboardManager.current
    val etabId = etabId0.ifEmpty { Store.byId("enseignants", ensId)?.s("etablissementId") ?: "" }
    val pages = remember { mutableStateListOf<ScanTS.Page>() }
    var dossiers by remember { mutableStateOf<List<ScanTS.Dossier>>(emptyList()) }
    var sel by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var etat by remember { mutableStateOf("") }
    var joindre by remember { mutableStateOf(true) }
    var qui by remember { mutableStateOf(false) }
    var remplacer by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    var edit by remember { mutableIntStateOf(-1) }
    var liste by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun travail(msg: String, f: suspend () -> Unit) {
        busy = true; etat = msg
        job = scope.launch {
            try { f() } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (x: Throwable) { etat = x.message ?: "Erreur" }
            busy = false
        }
    }
    fun ajouter(uris: List<android.net.Uri>) { if (uris.isNotEmpty()) travail("Préparation des pages…") { uris.forEach { u -> pages.addAll(withContext(Dispatchers.IO) { ScanTS.ouvrirUri(ctx, u) }) }; etat = if (pages.isEmpty()) "Aucune image lisible dans ce fichier." else "" } }
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages?.let { l -> ajouter(l.map { it.imageUri }) }
    }
    val camera = rememberCamera { b -> if (b != null) travail("Préparation de la page…") { val f = withContext(Dispatchers.IO) { ScanTS.save(ctx, b) }; pages.add(ScanTS.Page(java.util.UUID.randomUUID().toString(), f, "photo.jpg")); etat = "" } }
    val fichiers = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { ajouter(it) }
    val jsonPick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) travail("Lecture du JSON…") {
            val l = withContext(Dispatchers.IO) { ScanTS.importer(ctx.contentResolver.openInputStream(u)!!.use { String(it.readBytes(), Charsets.UTF_8) }, ensId, etabId) }
            dossiers = dossiers + l; etat = if (l.isEmpty()) "Aucun emploi du temps dans ce fichier JSON." else "${l.size} emploi(s) du temps à relire."
        }
    }
    fun scanner() {
        val a = act
        if (a == null) { camera(); return }
        val o = GmsDocumentScannerOptions.Builder().setGalleryImportAllowed(true).setPageLimit(40).setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG).setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
        GmsDocumentScanning.getClient(o).getStartScanIntent(a)
            .addOnSuccessListener { scanLauncher.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { camera() }   // scanner de Google indisponible : appareil photo du téléphone
    }
    fun assembler() { dossiers = ScanTS.assembler(pages, ensId); sel = 0; tick++ }
    fun lire() = travail("Lecture…") {
        val liste = withContext(Dispatchers.Default) { ScanTS.ens() }; var err = ""
        for ((i, p) in pages.toList().withIndex()) {
            if (p.fiche != null) continue
            etat = "Lecture de la page ${i + 1} sur ${pages.size}…"
            try { withContext(Dispatchers.IO) { ScanTS.lire(ctx, p, ensId, etabId, liste) } } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (x: Throwable) { err = (x.message ?: "Lecture impossible") + " Les pages non lues restent à lire ou à saisir."; break }
            tick++
        }
        assembler(); etat = err
    }
    val jointes = remember(ensId, etabId) {
        Store.list("enseignants").filter { if (ensId.isNotEmpty()) it.s("id") == ensId else etabId.isNotEmpty() && it.s("etablissementId") == etabId }
            .mapNotNull { e -> e.arr("attachments").lastOrNull { it.s("kind") == "feuille_personnelle" && Attach.local(ctx, it).exists() }?.let { e to it } }
    }
    fun ouvrirJointes(l: List<Pair<JSONObject, JSONObject>>) = travail("Ouverture des feuilles jointes…") {
        l.forEach { (e, a) -> pages.addAll(withContext(Dispatchers.IO) { try { ScanTS.ouvrir(ctx, Attach.local(ctx, a), a.s("titre"), e.s("id"), true) } catch (_: Throwable) { emptyList() } }) }; etat = ""
    }
    fun enregistrer(d: ScanTS.Dossier) = travail("Enregistrement et contrôle…") {
        withContext(Dispatchers.IO) { ScanTS.enregistrer(ctx, d, pages, taskId, joindre) }; tick++
        etat = "Emploi du temps de ${Store.byId("enseignants", d.ensId)?.s("nom") ?: ""} enregistré."
    }

    ScreenScaffold("Scanner un tableau", { job?.cancel(); Nav.pop() }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(14.dp)) {
            tick
            Button(onClick = { scanner() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Scanner avec l'appareil photo") }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { fichiers.launch(arrayOf("image/*", "application/pdf")) }, enabled = !busy) { BtnText("Images ou PDF", maxLines = 1, softWrap = false) }
                val sans = jointes.filter { it.first.arr("horaire").isEmpty() }
                if (sans.isNotEmpty()) OutlinedButton(onClick = { ouvrirJointes(sans) }, enabled = !busy) { BtnText("Feuilles jointes sans emploi du temps (${sans.size})", maxLines = 1, softWrap = false) }
                if (jointes.size > sans.size) OutlinedButton(onClick = { ouvrirJointes(jointes) }, enabled = !busy) { BtnText(if (ensId.isNotEmpty()) "Feuille déjà jointe" else "Toutes les feuilles jointes (${jointes.size})", maxLines = 1, softWrap = false) }
                OutlinedButton(onClick = { jsonPick.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }, enabled = !busy) { BtnText("Importer un JSON", maxLines = 1, softWrap = false) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
            if (etat.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { Text(etat, fontSize = 13.sp, color = InkFaint, modifier = Modifier.weight(1f)); if (busy) TextButton(onClick = { job?.cancel(); busy = false; etat = "Arrêté."; assembler() }) { BtnText("Arrêter", maxLines = 1, softWrap = false) } }
            if (pages.isEmpty() && dossiers.isEmpty()) EmptyState("Plusieurs feuilles, recto et verso, sont acceptées. Chaque page est redressée, lue et rattachée à l'enseignant(e). Rien n'est enregistré avant votre relecture.")
            if (pages.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pages.forEachIndexed { i, p -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val b = remember(p.id, tick) { ScanTS.load(p.file, 300)?.asImageBitmap() }
                        if (b != null) Image(b, "Page ${i + 1}", Modifier.size(104.dp, 140.dp), contentScale = ContentScale.Fit)
                        Row { IconButton(onClick = { travail("Rotation…") { withContext(Dispatchers.IO) { ScanTS.tourner(p.file, 90) }; p.fiche = null; tick++; etat = "" } }, enabled = !busy) { Icon(Icons.Default.Refresh, "Tourner") }
                            IconButton(onClick = { pages.removeAt(i); if (dossiers.isNotEmpty()) { dossiers = emptyList(); if (pages.any { it.fiche != null }) assembler() } }, enabled = !busy) { Icon(Icons.Default.Close, "Retirer") } }
                    } }
                }
                if (pages.any { it.fiche == null }) {
                    Button(onClick = { lire() }, enabled = !busy && Ai.visionReady(ctx), modifier = Modifier.fillMaxWidth()) { Text(if (pages.size > 1) "Lire les pages (${pages.count { it.fiche == null }})" else "Lire la page") }
                    if (!Ai.visionReady(ctx)) Text("Pour la lecture automatique, ajoutez votre clé Gemini (Plus → Paramètres → Assistant IA).", color = Warn, fontSize = 12.5.sp)
                    if (dossiers.isEmpty()) TextButton(onClick = { assembler() }, enabled = !busy) { BtnText("Saisir les séances à la main", maxLines = 1, softWrap = false) }
                }
            }
            if (dossiers.size > 1) ChipRow(dossiers.indices.associate { i -> i.toString() to ((if (dossiers[i].ok) "✓ " else "") + (Store.byId("enseignants", dossiers[i].ensId)?.s("nom") ?: "Feuille ${i + 1}")) }, sel.toString(), { if (it.isNotEmpty()) { sel = it.toInt(); edit = -1 } }, null)
            dossiers.getOrNull(sel)?.let { d ->
                val e = Store.byId("enseignants", d.ensId); val aVoir = d.lignes.count { !it.optBoolean("sur", true) }
                CardBox {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(e?.s("nom") ?: "Enseignant(e) à choisir", fontWeight = FontWeight.Bold); if (e != null && !d.ensSur) Text("à confirmer", color = Warn, fontSize = 12.sp) }
                        if (ensId.isEmpty()) TextButton(onClick = { qui = true }) { BtnText(if (e == null) "Choisir" else "Changer", maxLines = 1, softWrap = false) }
                    }
                    if (d.recoupe) Text("La grille correspond au récapitulatif de la fiche.", color = Brand, fontSize = 12.5.sp)
                    d.alertes.forEach { Text("⚠ $it", color = Warn, fontSize = 12.5.sp) }
                    d.page?.let { pages.getOrNull(it) }?.let { p ->
                        val b = remember(p.id, tick) { ScanTS.load(p.file, 1500)?.asImageBitmap() }
                        if (b != null) Box(Modifier.fillMaxWidth().then(if (zoom) Modifier.height(420.dp).horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState()) else Modifier)) {
                            Image(b, "Page scannée : toucher pour agrandir", (if (zoom) Modifier.width(900.dp) else Modifier.fillMaxWidth()).clickable { zoom = !zoom }, contentScale = ContentScale.FillWidth)
                        }
                    }
                }
                val noms = d.lignes.map { it.s("classe") }.filter { it.isNotEmpty() }.distinct().sorted()
                if (noms.isNotEmpty()) CardBox {
                    Text("Classes lues", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp); Text("Une écriture corrigée ici change dans toutes ses séances.", fontSize = 12.sp, color = InkFaint)
                    noms.forEach { n -> key(n, d) { var v by remember { mutableStateOf(n) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(v, { v = it }, Modifier.weight(1f), singleLine = true); Text("  × ${d.lignes.count { it.s("classe") == n }}", fontSize = 12.sp, color = InkFaint)
                            if (v.trim() != n && v.isNotBlank()) TextButton(onClick = { d.lignes.filter { it.s("classe") == n }.forEach { it.put("classe", v.trim()) }; tick++ }) { BtnText("OK", maxLines = 1, softWrap = false) }
                        } } }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Séances (${d.lignes.size}) · " + if (aVoir == 0) "tout est vérifié" else "$aVoir à vérifier", Modifier.weight(1f))
                    if (aVoir > 0) TextButton(onClick = { d.lignes.filter { it.s("classe").isNotBlank() }.forEach { it.put("sur", true) }; tick++ }) { BtnText("Tout vérifié", maxLines = 1, softWrap = false) }
                }
                GrilleSeances(d.lignes, edit, tick, { edit = if (edit == it) -1 else it }) { j, a, b -> d.lignes.add(JSONObject().put("jour", j).put("debut", a).put("fin", b).put("classe", "").put("salle", "").put("sur", true)); edit = d.lignes.size - 1; tick++ }
                if (!liste) Text("Touchez une séance pour la corriger, une case vide pour en ajouter une.", fontSize = 12.sp, color = InkFaint)
                d.lignes.toList().forEachIndexed { i, l -> if (liste || i == edit) key(d, l) { CardBox {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val sur = l.optBoolean("sur", true)
                        IconButton(onClick = { l.put("sur", !sur); tick++ }) { Icon(if (sur) Icons.Default.Check else Icons.Default.Warning, if (sur) "Vérifié" else "À vérifier", tint = if (sur) Brand else Warn) }
                        Box(Modifier.weight(1f)) { SelectField("Jour", Ref.JOURS.associateWith { it }, l.s("jour"), { l.put("jour", it); tick++ }) }
                        IconButton(onClick = { d.lignes.removeAt(i); edit = -1; tick++ }) { Icon(Icons.Default.Delete, "Retirer", tint = Danger) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TimeField("Début", l.s("debut"), { l.put("debut", it); tick++ }, Modifier.weight(1f)); TimeField("Fin", l.s("fin"), { l.put("fin", it); tick++ }, Modifier.weight(1f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TextFieldRow("Classe", l.s("classe"), { l.put("classe", it).put("sur", true); tick++ }, modifier = Modifier.weight(1.6f)); TextFieldRow("Salle", l.s("salle"), { l.put("salle", it); tick++ }, modifier = Modifier.weight(1f)) }
                } } }
                TextButton(onClick = { liste = !liste }) { BtnText(if (liste) "Masquer la liste" else "Liste détaillée des séances", maxLines = 1, softWrap = false) }
                OutlinedButton(onClick = { val z = d.lignes.lastOrNull(); d.lignes.add(JSONObject().put("jour", z?.s("jour") ?: "Lundi").put("debut", z?.s("fin")?.ifEmpty { null } ?: "08:00").put("fin", "").put("classe", "").put("salle", z?.s("salle") ?: "").put("sur", true)); edit = d.lignes.size - 1; tick++ }) { Icon(Icons.Default.Add, null); Text("Ajouter une séance") }
                if (d.pages.any { pages.getOrNull(it)?.deja == false }) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(joindre, { joindre = it }); Text("Joindre le scan à la fiche", fontSize = 13.sp) }
                if (aVoir > 0) Text("Les séances non confirmées porteront « à vérifier » et resteront en attente au contrôle.", fontSize = 12.sp, color = InkFaint)
                Button(onClick = { if (e != null && e.arr("horaire").isNotEmpty() && !d.ok) remplacer = true else enregistrer(d) }, enabled = !busy && e != null && d.lignes.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text(if (d.ok) "Enregistrer de nouveau" else "Enregistrer et contrôler") }
                TextButton(onClick = { clip.setText(AnnotatedString(ScanTS.json(d))); toast(ctx, "JSON copié.") }) { BtnText("Copier le JSON", maxLines = 1, softWrap = false) }
                d.verdict?.let { v -> CardBox { Text("Contrôle", fontWeight = FontWeight.SemiBold); ControleMotifs(v) } }
                if (remplacer) ConfirmDialog("Remplacer l'emploi du temps ?", "L'emploi du temps déjà enregistré de ${e?.s("nom")} (${e?.arr("horaire")?.size} séance(s)) sera remplacé par celui du scan.", "Remplacer", { remplacer = false }) { remplacer = false; enregistrer(d) }
            }
            Spacer(Modifier.height(60.dp))
        }
    }
    if (qui) PickerDialog("À qui est cette feuille ?", Store.list("enseignants").let { l -> if (etabId.isEmpty()) l else l.filter { it.s("etablissementId") == etabId } + l.filter { it.s("etablissementId") != etabId } }, { it.s("nom") }, { listOf(it.s("ppr"), etabName(it.s("etablissementId"))).filter { x -> x.isNotEmpty() }.joinToString(" · ") }, { qui = false }) { o ->
        if (o != null) dossiers.getOrNull(sel)?.let { it.ensId = o.s("id"); it.ensSur = true; tick++ }; qui = false
    }
}

/** Emploi du temps graphique (jours × heures) : vert, lecture sûre ; orange, à vérifier ; rouge, deux séances au même moment. */
@Composable
private fun GrilleSeances(lignes: List<JSONObject>, sel: Int, tick: Int, ouvrir: (Int) -> Unit, ajouter: (String, String, String) -> Unit) {
    val m = remember(lignes, tick, lignes.size) { ScanTS.modele(lignes) } ?: return
    val g = 74.dp; val large = 600.dp; val h = 44.dp; val t = 22.dp
    Box(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        Box(Modifier.size(g + large, t + h * 6)) {
            val jours = Ref.JOURS.take(6)
            jours.forEachIndexed { k, j -> Text(j, Modifier.offset(0.dp, t + h * k + 13.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
            val hs = m.getJSONArray("heures")
            for (x in 0 until hs.length()) { val c = hs.getJSONObject(x); val left = g + large * c.getDouble("x").toFloat(); val w = large * c.getDouble("w").toFloat()
                Text(c.s("h"), Modifier.offset(left, 2.dp), fontSize = 11.sp, color = InkFaint)
                jours.forEachIndexed { k, j -> Box(Modifier.offset(left, t + h * k).size(w, h).border(0.5.dp, InkFaint.copy(alpha = 0.35f)).clickable(onClickLabel = "Ajouter $j ${c.s("h")}") { ajouter(j, c.s("h"), c.s("fin")) }) } }
            val bs = m.getJSONArray("blocs")
            for (x in 0 until bs.length()) { val b = bs.getJSONObject(x); val i = b.getInt("i"); val l = lignes.getOrNull(i) ?: continue
                val ok = l.optBoolean("sur", true) && l.s("classe").isNotBlank(); val c = if (b.optBoolean("conflit")) Danger else if (ok) Brand else Warn
                Column(Modifier.offset(g + large * b.getDouble("x").toFloat() + 1.5.dp, t + h * b.getInt("j") + 2.dp).size(large * b.getDouble("w").toFloat() - 3.dp, h - 4.dp).clip(RoundedCornerShape(7.dp)).background(c.copy(alpha = 0.2f)).border(if (i == sel) 2.5.dp else 1.3.dp, c, RoundedCornerShape(7.dp)).clickable { ouvrir(i) }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text((if (ok) "" else "? ") + l.s("classe"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    if (l.s("salle").isNotEmpty()) Text(l.s("salle"), fontSize = 9.5.sp, color = InkFaint, maxLines = 1)
                } }
        }
    }
}

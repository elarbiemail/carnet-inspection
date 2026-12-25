import SwiftUI
import AppKit
import UniformTypeIdentifiers

/// D'où vient la demande : tâche de validation, fiche enseignant(e) ou fiche établissement.
struct ScanContexte { var ensId = ""; var etabId = ""; var taskId = "" }

struct ScanPage: Identifiable { let id = UUID(); var image: CGImage; var source: String; var ensId = ""; var lecture: ScanTS.Lecture? = nil; var deja = false }
struct ScanLigne: Identifiable { let id = UUID(); var jour = "Lundi", debut = "08:00", fin = "09:00", classe = "", salle = ""; var sur = true }
struct ScanDossier: Identifiable {
    let id = UUID(); var page: Int?; var pages: [Int]; var ensId: String; var ensSur: Bool; var lignes: [ScanLigne]; var alertes: [String]; var recoupe = false
    var fiche: [String: Any] = [:]; var enregistre = false; var verdict: Rec = [:]
}

@MainActor @Observable
final class ScanModel {
    var ctx: ScanContexte
    var pages: [ScanPage] = []
    var dossiers: [ScanDossier] = []
    var sel: UUID? = nil
    var busy = false; var etat = ""; var avance = 0.0
    private var tache: Task<Void, Never>? = nil
    init(_ c: ScanContexte) { ctx = c }

    var etabId: String { ctx.etabId.or(Store.shared.byId("enseignants", ctx.ensId)?.s("etablissementId") ?? "") }
    func cycle(_ ensId: String) -> String {
        let e = Store.shared.byId("enseignants", ensId)
        let c = Store.shared.byId("etablissements", (e?.s("etablissementId") ?? "").or(etabId))?.s("cycle") ?? ""
        return c == "college" || c == "qualifiant" ? c : ["college", "qualifiant"].contains(e?.s("cycleEns") ?? "") ? e!.s("cycleEns") : ""
    }
    private var ens: [[String: Any]] {
        Store.shared.list("enseignants").map { ["id": $0.s("id"), "nom": $0.s("nom"), "nomFr": $0.s("nomFr"), "nomAr": $0.s("nomAr"), "ppr": $0.s("ppr"), "etablissementId": $0.s("etablissementId")] }
    }

    func ajouter(_ urls: [URL], ensId: String = "", deja: Bool = false, nom: String? = nil) {
        for u in urls {
            let acces = u.startAccessingSecurityScopedResource(); defer { if acces { u.stopAccessingSecurityScopedResource() } }
            for g in ScanTS.images(u) { pages.append(ScanPage(image: g, source: nom ?? u.lastPathComponent, ensId: ensId, deja: deja)) }
        }
        if pages.isEmpty { Toast.show("Aucune image lisible dans ce fichier.") }
    }
    /// Feuilles personnelles déjà jointes aux fiches (de l'établissement ou de l'enseignant(e)).
    func feuillesJointes(sansHoraire: Bool) -> [(Rec, Rec)] {
        Store.shared.list("enseignants").filter { ctx.ensId.isEmpty ? (!etabId.isEmpty && $0.s("etablissementId") == etabId) : $0.s("id") == ctx.ensId }
            .filter { !sansHoraire || $0.arr("horaire").isEmpty }
            .compactMap { e in e.arr("attachments").last { $0.s("kind") == "feuille_personnelle" }.map { (e, $0) } }
    }
    func ajouterJointes(sansHoraire: Bool) {
        let l = feuillesJointes(sansHoraire: sansHoraire); busy = true; etat = "Ouverture des feuilles jointes…"
        tache = Task {
            for (e, a) in l { if let u = try? await Attach.ensureLocal(a) { ajouter([u], ensId: e.s("id"), deja: true, nom: a.s("id")) } }
            busy = false; if !pages.isEmpty { lire() }
        }
    }
    func arreter() { tache?.cancel(); busy = false; etat = "Lecture arrêtée." }

    func lire() {
        guard !pages.isEmpty else { return }
        tache?.cancel(); busy = true; avance = 0; dossiers = []; sel = nil
        let etab = etabId, unSeul = ctx.ensId, liste = ens
        tache = Task {
            let studio = await ScanTS.studioDisponible()
            var infos: [[String: Any]] = []; let n = Double(pages.count)
            for i in pages.indices {
                if Task.isCancelled { return }
                etat = "Page \(i + 1) sur \(pages.count) : redressement et lecture…"; avance = Double(i) / n
                let img = pages[i].image, connu = pages[i].ensId, cyc = cycle(connu.or(unSeul)), src = pages[i].source, dejaLu = pages[i].lecture != nil
                let (g, l0): (CGImage, ScanTS.Lecture) = await Task.detached(priority: .userInitiated) { let g = dejaLu ? img : ScanTS.affiner(img); return (g, ScanTS.lire(g, cycle: cyc)) }.value
                if Task.isCancelled { return }
                var l = l0; pages[i].image = g
                if l.grille, studio, let x = l.extrait {
                    etat = "Page \(i + 1) sur \(pages.count) : seconde lecture de la grille…"; avance = (Double(i) + 0.4) / n
                    if let t = await ScanTS.tableau(x) { let m = l; l = await Task.detached { var y = m; ScanTS.relire(&y, tableau: t, cycle: cyc); return y }.value }
                }
                pages[i].lecture = l
                var qui: [String: Any] = connu.isEmpty ? [:] : ["id": connu, "sur": true]
                if qui.isEmpty { let tx = l.textes + [(src as NSString).deletingPathExtension]
                    qui = await Task.detached { ScanTS.call(["op": "reconnaitre", "textes": tx, "ens": liste, "ctx": ["etablissementId": etab]])["ens"] as? [String: Any] ?? [:] }.value }
                infos.append(["grille": l.grille, "id": qui["id"] as? String ?? "", "sur": qui["sur"] as? Bool ?? false, "source": src])
            }
            let ds = ScanTS.call(["op": "assembler", "pages": infos])["dossiers"] as? [[String: Any]] ?? []
            dossiers = ds.map { d in
                let p = (d["page"] as? NSNumber)?.intValue ?? 0, ps = (d["pages"] as? [NSNumber])?.map(\.intValue) ?? [p]
                let lu = d["id"] as? String ?? ""
                var x = ScanDossier(page: p, pages: ps, ensId: unSeul.or(lu), ensSur: !unSeul.isEmpty || (d["sur"] as? Bool ?? false), lignes: [], alertes: [])
                self.remplir(&x, pages[p].lecture?.fiche ?? [:])
                if !unSeul.isEmpty, !lu.isEmpty, lu != unSeul, d["sur"] as? Bool == true, let a = Store.shared.byId("enseignants", lu) { x.alertes.insert("Cette feuille semble être celle de \(a.s("nom")).", at: 0) }
                if x.lignes.isEmpty { x.alertes.append("Grille non reconnue sur cette page : essayez « Relire avec Gemini » ou saisissez les séances.") }
                return x
            }
            sel = dossiers.first?.id; busy = false
            etat = "\(dossiers.count) tableau(x) lu(s)" + (studio ? "." : " (LeStudio IA fermé : une seule lecture).")
        }
    }
    func remplir(_ d: inout ScanDossier, _ f: [String: Any]) {
        d.fiche = f
        d.lignes = ((f["horaire"] as? [[String: Any]]) ?? []).map { h in
            let c = h["classe"] as? String ?? ""
            return ScanLigne(jour: h["jour"] as? String ?? "Lundi", debut: h["debut"] as? String ?? "", fin: h["fin"] as? String ?? "", classe: c == "Classe ?" ? "" : c, salle: h["salle"] as? String ?? "", sur: h["sur"] as? Bool ?? true)
        }
        d.alertes = f["alertes"] as? [String] ?? []; d.recoupe = f["recoupe"] as? Bool ?? false
    }
    func relireGemini(_ id: UUID) {
        guard let k = dossiers.firstIndex(where: { $0.id == id }), let p = dossiers[k].page else { return }
        busy = true; etat = "Relecture avec Gemini…"; avance = 0.5
        let g = pages[p].image, cyc = cycle(dossiers[k].ensId), local = dossiers[k].fiche
        tache = Task {
            do { let f = try await ScanTS.gemini(g, cycle: cyc); if let j = dossiers.firstIndex(where: { $0.id == id }) { remplir(&dossiers[j], ScanTS.fusion(f, local)) }; etat = "Les deux lectures ont été comparées." }
            catch { etat = error.localizedDescription }
            busy = false
        }
    }
    func importerJSON(_ u: URL) {
        guard let s = try? String(contentsOf: u, encoding: .utf8) else { return }
        let l = ScanTS.call(["op": "lire", "texte": s, "opts": ["cycle": cycle(ctx.ensId)]])["fiches"] as? [[String: Any]] ?? []
        let liste = ens
        for f in l {
            let q = ScanTS.call(["op": "rapprocher", "fiche": f, "ens": liste, "ctx": ["etablissementId": etabId]])["ens"] as? [String: Any] ?? [:]
            var d = ScanDossier(page: nil, pages: [], ensId: ctx.ensId.or(q["id"] as? String ?? ""), ensSur: q["sur"] as? Bool ?? false, lignes: [], alertes: [])
            remplir(&d, f); if !d.lignes.isEmpty { dossiers.append(d) }
        }
        if dossiers.isEmpty { Toast.show("Aucun emploi du temps dans ce fichier JSON.") } else { sel = sel ?? dossiers.first?.id; etat = "\(dossiers.count) tableau(x)." }
    }
    func json(_ d: ScanDossier) -> String {
        let e = Store.shared.byId("enseignants", d.ensId) ?? [:]
        let o: [String: Any] = ["nom": e.s("nom"), "nomAr": e.s("nomAr"), "ppr": e.s("ppr"), "etablissement": Store.shared.etabName(e.s("etablissementId")), "matiere": e.s("matiere"),
                                "recap": d.fiche["recap"] ?? [], "totalHeures": d.fiche["total"] ?? 0,
                                "horaire": d.lignes.map { ["jour": $0.jour, "debut": $0.debut, "fin": $0.fin, "classe": $0.classe, "salle": $0.salle, "sur": $0.sur] as [String: Any] }]
        return (try? JSONSerialization.data(withJSONObject: o, options: [.prettyPrinted, .sortedKeys])).flatMap { String(data: $0, encoding: .utf8) } ?? "{}"
    }

    /// Enregistre l'emploi du temps relu, joint le scan, puis contrôle le tableau.
    func enregistrer(_ id: UUID, joindre: Bool) {
        guard let k = dossiers.firstIndex(where: { $0.id == id }) else { return }
        let st = Store.shared, d = dossiers[k]; guard var e = st.byId("enseignants", d.ensId) else { return }
        let h = d.lignes.map { ["jour": $0.jour, "debut": $0.debut, "fin": $0.fin, "classe": $0.classe, "salle": $0.salle, "sur": $0.sur] as [String: Any] }
        let r = ScanTS.call(["op": "enregistrer", "horaire": h, "matiere": e.s("matiere")])["horaire"] as? [[String: Any]] ?? []
        e.setArr("horaire", r.map { x in x.reduce(into: Rec()) { $0[$1.key] = .string($1.value as? String ?? "") } })
        st.upsert("enseignants", e)
        if joindre, !d.enregistre {
            let dir = FileManager.default.temporaryDirectory.appendingPathComponent("scan-" + UUID().uuidString); try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let base = [e.s("ppr"), e.s("nom")].filter { !$0.isEmpty }.joined(separator: "_").replacingOccurrences(of: #"[^\p{L}\d]+"#, with: "_", options: .regularExpression) + "_feuille_personnelle"
            let u = dir.appendingPathComponent(base + ".pdf"); let imgs = d.pages.filter { !pages[$0].deja }.map { pages[$0].image }
            if !imgs.isEmpty, Self.pdf(imgs, u), Attach.add("enseignants", e.s("id"), urls: [u]) > 0, var x = st.byId("enseignants", e.s("id")) {
                var a = x.arr("attachments"); if !a.isEmpty { a[a.count - 1]["kind"] = "feuille_personnelle"; a[a.count - 1]["annee"] = .string(Docs.anneeScolaire()); x.setArr("attachments", a); st.upsert("enseignants", x) }
            }
            try? FileManager.default.removeItem(at: dir)
        }
        var f: Rec = ["enseignantId": .string(e.s("id")), "nom": .string(e.s("nom")), "ppr": .string(e.s("ppr")), "statut": "en_attente", "observation": ""]
        if !ctx.taskId.isEmpty, var t = st.byId("tasks", ctx.taskId) {
            var fs = t.arr("feuilles"); let i = fs.firstIndex { $0.s("enseignantId") == e.s("id") }
            f = ControleTS.controler(t, i.map { fs[$0] } ?? f); if let i { fs[i] = f } else { fs.append(f) }
            t.setArr("feuilles", fs); st.upsert("tasks", t)
        } else { f = ControleTS.controler([:], f) }
        dossiers[k].enregistre = true; dossiers[k].verdict = f
        Toast.show("Emploi du temps de \(e.s("nom")) enregistré.")
    }
    private static func pdf(_ l: [CGImage], _ u: URL) -> Bool {
        var box = CGRect(x: 0, y: 0, width: 595, height: 842)
        guard let c = CGContext(u as CFURL, mediaBox: &box, nil) else { return false }
        for g0 in l {
            guard let d = ScanTS.jpeg(g0, 0.7), let src = CGImageSourceCreateWithData(d as CFData, nil), let g = CGImageSourceCreateImageAtIndex(src, 0, nil) else { continue }
            var b = g.width > g.height ? CGRect(x: 0, y: 0, width: 842, height: 595) : box
            c.beginPage(mediaBox: &b); let k = min(b.width / CGFloat(g.width), b.height / CGFloat(g.height)), w = CGFloat(g.width) * k, h = CGFloat(g.height) * k
            c.draw(g, in: CGRect(x: (b.width - w) / 2, y: (b.height - h) / 2, width: w, height: h)); c.endPage()
        }
        c.closePDF(); return true
    }
}

enum ScanWindow {
    private static var fenetre: NSWindow?
    @MainActor static func open(_ c: ScanContexte) {
        fenetre?.close()
        let w = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 1180, height: 760), styleMask: [.titled, .closable, .resizable, .miniaturizable], backing: .buffered, defer: false)
        w.title = "Scanner un tableau de service"; w.isReleasedWhenClosed = false; w.minSize = NSSize(width: 940, height: 600)
        w.contentView = NSHostingView(rootView: ScanServiceView(m: ScanModel(c)).environment(Store.shared))
        w.center(); w.makeKeyAndOrderFront(nil); fenetre = w
    }
}

struct ScanServiceView: View {
    @Bindable var m: ScanModel
    @Environment(Store.self) private var store
    @State private var survol = false
    @State private var joindre = true
    @State private var remplacer: UUID? = nil
    @State private var pageEntiere = false

    var body: some View {
        VStack(spacing: 0) {
            barre.padding(10)
            if m.busy { ProgressView(value: m.avance).padding(.horizontal, 10) }
            if !m.etat.isEmpty { HStack { Text(m.etat).font(.caption).foregroundStyle(.secondary); Spacer(); if m.busy { Button("Arrêter") { m.arreter() }.controlSize(.small) } }.padding(.horizontal, 12).padding(.vertical, 4) }
            Divider()
            if m.dossiers.isEmpty { accueil } else {
                HSplitView {
                    if m.dossiers.count > 1 {
                        List(m.dossiers, selection: $m.sel) { d in
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(store.byId("enseignants", d.ensId)?.s("nom") ?? "Enseignant(e) à choisir").lineLimit(1)
                                    Text("\(d.lignes.count) séance(s) · \(d.lignes.filter { !$0.sur }.count) à vérifier").font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer(); if d.enregistre { Image(systemName: "checkmark.circle.fill").foregroundStyle(.green) }
                            }.tag(d.id)
                        }.frame(minWidth: 190, idealWidth: 220, maxWidth: 280)
                    }
                    if let i = m.dossiers.firstIndex(where: { $0.id == m.sel }) { revue(i) }
                }
            }
        }
        .frame(minWidth: 920, minHeight: 560)
        .onDrop(of: [.fileURL], isTargeted: $survol) { ps in
            for p in ps { _ = p.loadObject(ofClass: URL.self) { u, _ in if let u { DispatchQueue.main.async { m.ajouter([u]) } } } }
            return true
        }
        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(Color.brand, style: StrokeStyle(lineWidth: 3, dash: [7])).opacity(survol ? 1 : 0))
        .confirmationDialog("Remplacer l'emploi du temps déjà enregistré ?", isPresented: Binding(get: { remplacer != nil }, set: { if !$0 { remplacer = nil } })) {
            Button("Remplacer") { if let r = remplacer { m.enregistrer(r, joindre: joindre) }; remplacer = nil }
        } message: { Text("L'emploi du temps actuel de cet(te) enseignant(e) sera remplacé par celui du scan.") }
    }

    private var barre: some View {
        HStack(spacing: 10) {
            Button { let p = NSOpenPanel(); p.allowedContentTypes = [.image, .pdf]; p.allowsMultipleSelection = true; if p.runModal() == .OK { m.ajouter(p.urls) } } label: { Label("Image ou PDF…", systemImage: "doc.viewfinder") }
            Button { CameraCaptureWindow.open(.piece) { u in m.ajouter([u]); try? FileManager.default.removeItem(at: u.deletingLastPathComponent()) } } label: { Label("Photographier…", systemImage: "camera") }
            let tous = m.feuillesJointes(sansHoraire: false).count, sans = m.feuillesJointes(sansHoraire: true).count
            if tous > 0 {
                Menu {
                    if sans > 0 { Button("Enseignant(e)s sans emploi du temps (\(sans))") { m.ajouterJointes(sansHoraire: true) } }
                    Button("Toutes les feuilles jointes (\(tous))") { m.ajouterJointes(sansHoraire: false) }
                } label: { Label("Feuilles déjà jointes", systemImage: "paperclip") }.fixedSize()
            }
            Button { let p = NSOpenPanel(); p.allowedContentTypes = [.json]; if p.runModal() == .OK, let u = p.url { m.importerJSON(u) } } label: { Label("Importer un JSON…", systemImage: "curlybraces") }
            Spacer()
            if !m.pages.isEmpty {
                Text("\(m.pages.count) page(s)").foregroundStyle(.secondary)
                Button { m.pages = []; m.dossiers = []; m.etat = "" } label: { Image(systemName: "trash") }.help("Tout retirer")
                Button { m.lire() } label: { Label(m.dossiers.isEmpty ? "Lire" : "Relire", systemImage: "text.viewfinder") }.buttonStyle(.borderedProminent)
            }
        }.disabled(m.busy)
    }
    private var accueil: some View {
        ScrollView {
            if m.pages.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: "doc.viewfinder").font(.system(size: 46)).foregroundStyle(.secondary)
                    Text("Glissez ici les feuilles personnelles photographiées ou scannées").font(.headline)
                    Text("Plusieurs feuilles, recto et verso, à l'endroit ou non : chaque page est redressée, lue et rattachée à l'enseignant(e).\nRien n'est enregistré avant votre relecture.").multilineTextAlignment(.center).foregroundStyle(.secondary)
                }.frame(maxWidth: .infinity).padding(.top, 110)
            } else {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 170), spacing: 14)], spacing: 14) {
                    ForEach(m.pages) { p in
                        VStack {
                            Image(decorative: p.image, scale: 1).resizable().scaledToFit().frame(height: 210).border(.secondary.opacity(0.3))
                            HStack {
                                Button { if let i = m.pages.firstIndex(where: { $0.id == p.id }) { m.pages[i].image = ScanTS.tourner(p.image, .right) } } label: { Image(systemName: "rotate.right") }
                                Button { m.pages.removeAll { $0.id == p.id } } label: { Image(systemName: "trash") }
                            }.buttonStyle(.borderless).disabled(m.busy)
                        }
                    }
                }.padding(16)
            }
        }
    }

    @ViewBuilder private func revue(_ i: Int) -> some View {
        let d = m.dossiers[i], e = store.byId("enseignants", d.ensId), aVoir = d.lignes.filter { !$0.sur }.count
        VSplitView {
            if let p = d.page, p < m.pages.count {
                let g = pageEntiere ? m.pages[p].image : (m.pages[p].lecture?.extrait ?? m.pages[p].image)
                ScrollView([.vertical, .horizontal]) { Image(decorative: g, scale: 1).resizable().scaledToFit().frame(width: pageEntiere ? 900 : 880) }
                    .frame(minHeight: 170, idealHeight: 330).background(Color.secondary.opacity(0.08))
                    .overlay(alignment: .topTrailing) { Toggle("Page entière", isOn: $pageEntiere).toggleStyle(.button).controlSize(.small).padding(8) }
            }
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Picker("Enseignant(e)", selection: $m.dossiers[i].ensId) {
                            Text("— Choisir —").tag("")
                            let l = store.list("enseignants").sorted { norm($0.s("nom")) < norm($1.s("nom")) }, et = m.etabId
                            if !et.isEmpty { Section(store.etabName(et)) { ForEach(l.filter { $0.s("etablissementId") == et }, id: \.id) { Text($0.s("nom")).tag($0.s("id")) } } }
                            Section("Tous") { ForEach(l.filter { et.isEmpty || $0.s("etablissementId") != et }, id: \.id) { Text($0.s("nom") + " — " + store.etabName($0.s("etablissementId"))).tag($0.s("id")) } }
                        }.frame(maxWidth: 420)
                        if !d.ensSur && !d.ensId.isEmpty { Label("à confirmer", systemImage: "questionmark.circle").font(.caption).foregroundStyle(.orange) }
                        Spacer()
                        if d.page != nil && !Ai.geminiKey.isEmpty { Button { m.relireGemini(d.id) } label: { Label("Relire avec Gemini", systemImage: "sparkles") }.disabled(m.busy) }
                        Button { NSPasteboard.general.clearContents(); NSPasteboard.general.setString(m.json(d), forType: .string); Toast.show("JSON copié.") } label: { Label("Copier le JSON", systemImage: "curlybraces") }
                    }
                    if d.recoupe { Label("La grille correspond au récapitulatif de la fiche.", systemImage: "checkmark.seal").foregroundStyle(.green).font(.callout) }
                    ForEach(d.alertes, id: \.self) { a in Label(a, systemImage: "exclamationmark.triangle").font(.callout).foregroundStyle(.orange) }
                    classes(i)
                    HStack {
                        Text("Séances (\(d.lignes.count))").font(.headline)
                        Text(aVoir == 0 ? "tout est vérifié" : "\(aVoir) à vérifier").foregroundStyle(aVoir == 0 ? .green : .orange)
                        Spacer()
                        if aVoir > 0 { Button("J'ai tout vérifié") { for k in m.dossiers[i].lignes.indices where !m.dossiers[i].lignes[k].classe.trimmed.isEmpty { m.dossiers[i].lignes[k].sur = true } } }
                    }
                    ForEach($m.dossiers[i].lignes) { $l in
                        HStack(spacing: 8) {
                            Button { l.sur.toggle() } label: { Image(systemName: l.sur ? "checkmark.circle.fill" : "exclamationmark.circle").foregroundStyle(l.sur ? .green : .orange) }.buttonStyle(.plain).help(l.sur ? "Vérifié" : "À vérifier : touchez pour confirmer")
                            Picker("", selection: $l.jour) { ForEach(Ref.JOURS, id: \.self) { Text($0).tag($0) } }.labelsHidden().frame(width: 110)
                            TextField("Début", text: $l.debut).frame(width: 58)
                            TextField("Fin", text: $l.fin).frame(width: 58)
                            TextField("Classe", text: $l.classe).frame(minWidth: 130)
                            TextField("Salle", text: $l.salle).frame(width: 70)
                            Button { m.dossiers[i].lignes.removeAll { $0.id == l.id } } label: { Image(systemName: "trash") }.buttonStyle(.borderless)
                        }
                    }
                    Button { var n = m.dossiers[i].lignes.last ?? ScanLigne(); n = ScanLigne(jour: n.jour, debut: n.fin, fin: "", classe: "", salle: n.salle, sur: true); m.dossiers[i].lignes.append(n) } label: { Label("Ajouter une séance", systemImage: "plus") }.buttonStyle(.brandLink)
                    if d.enregistre { Divider(); Text("Contrôle").font(.headline); ControleMotifs(f: d.verdict) }
                }.padding(14)
            }.frame(minHeight: 230)
        }
        .safeAreaInset(edge: .bottom) {
            HStack {
                if d.pages.contains(where: { $0 < m.pages.count && !m.pages[$0].deja }) { Toggle("Joindre le scan à la fiche", isOn: $joindre).toggleStyle(.checkbox) }
                if aVoir > 0 { Text("Les séances non confirmées porteront « à vérifier » et resteront en attente au contrôle.").font(.caption).foregroundStyle(.secondary) }
                Spacer()
                Button { if let e, !e.arr("horaire").isEmpty, !d.enregistre { remplacer = d.id } else { m.enregistrer(d.id, joindre: joindre) } } label: { Label(d.enregistre ? "Enregistrer de nouveau" : "Enregistrer et contrôler", systemImage: "checkmark.seal") }
                    .buttonStyle(.borderedProminent).disabled(e == nil || d.lignes.isEmpty || m.busy)
            }.padding(10).background(.bar)
        }
    }
    /// Une classe corrigée ici l'est dans toutes ses séances.
    @ViewBuilder private func classes(_ i: Int) -> some View {
        let noms = m.dossiers[i].lignes.map(\.classe).filter { !$0.isEmpty }.uniqued().sorted()
        if !noms.isEmpty {
            Text("Classes lues — corrigez une écriture ici, elle change dans toutes ses séances").font(.callout.weight(.semibold))
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 190), spacing: 8)], alignment: .leading, spacing: 6) {
                ForEach(noms, id: \.self) { n in ClasseChamp(nom: n, nb: m.dossiers[i].lignes.filter { $0.classe == n }.count) { v in
                    for k in m.dossiers[i].lignes.indices where m.dossiers[i].lignes[k].classe == n { m.dossiers[i].lignes[k].classe = v }
                } }
            }
        }
    }
}
private struct ClasseChamp: View {
    let nom: String; let nb: Int; let change: (String) -> Void
    @State private var v = ""
    var body: some View {
        HStack(spacing: 5) {
            TextField("Classe", text: $v).onSubmit { appliquer() }
            Text("× \(nb)").font(.caption).foregroundStyle(.secondary)
            if v.trimmed != nom && !v.trimmed.isEmpty { Button("OK") { appliquer() }.controlSize(.small) }
        }.onAppear { v = nom }
    }
    private func appliquer() { let t = v.trimmed; if !t.isEmpty && t != nom { change(t) } }
}

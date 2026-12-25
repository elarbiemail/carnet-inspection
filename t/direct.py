def F(p):
    return open(p,encoding='utf8').read()
def W(p,s): open(p,'w',encoding='utf8').write(s)
def r(s,a,b):
    assert s.count(a)>=1,a[:90]; return s.replace(a,b,1)
p='Views/CameraCapture.swift'; s=F(p)
s=r(s,"    private var finRafale: (([CGImage]) -> Void)?\n","    private var finRafale: (([CGImage]) -> Void)?\n    private var noRafale = 0\n")
s=r(s,"""            self.rafale = []
            self.finRafale""","""            self.noRafale += 1; let no = self.noRafale
            self.rafale = []
            // caméra lente ou arrêtée : on prend ce qui est arrivé
            self.fileImages.asyncAfter(deadline: .now() + 2.5) {
                guard self.noRafale == no, let f = self.finRafale else { return }
                let l = self.rafale ?? []; self.rafale = nil; self.finRafale = nil
                DispatchQueue.global(qos: .userInitiated).async { f(l) }
            }
            self.finRafale""")
i=s.index("        // caméra lente ou arrêtée : on prend ce qui est arrivé\n        fileImages.asyncAfter"); j=s.index("    private static let calcul")
s=s[:i]+"    }\n"+s[j:]
s=r(s,"c.isVideoMirrored = !vueBureau && principal","c.isVideoMirrored = !vueBureau && !pleineDefinition && principal")
W(p,s)
p='Services/ScanTS.swift'; s=F(p)
i=s.index("    /// Photo : feuille détectée, perspective corrigée"); j=s.index("    private static func moyenne(_ g: CGImage)")
s=s[:i]+'''    /// Redressement appliqué à une photo : coins de la feuille (origine en bas à gauche) puis rotation.
    struct Geometrie {
        var coins: [CGPoint]? = nil; var sens: CGImagePropertyOrientation = .up
        /// Point de la page redressée (0…1, origine en haut à gauche) → point de l'image filmée.
        func brut(_ p: CGPoint) -> CGPoint {
            var u = p.x, v = p.y
            switch sens { case .down: (u, v) = (1 - u, 1 - v); case .right: (u, v) = (v, 1 - u); case .left: (u, v) = (1 - v, u); default: break }
            guard let q = coins else { return CGPoint(x: u, y: v) }
            let x = q.map(\\.x), y = q.map { 1 - $0.y }
            let ax = x[1] - x[2], bx = x[3] - x[2], sx = x[0] - x[1] + x[2] - x[3], ay = y[1] - y[2], by = y[3] - y[2], sy = y[0] - y[1] + y[2] - y[3]
            let den = ax * by - bx * ay; guard abs(den) > 1e-9 else { return p }
            let g = (sx * by - bx * sy) / den, h = (ax * sy - sx * ay) / den, w = g * u + h * v + 1
            return CGPoint(x: ((x[1] - x[0] + g * x[1]) * u + (x[3] - x[0] + h * x[3]) * v + x[0]) / w, y: ((y[1] - y[0] + g * y[1]) * u + (y[3] - y[0] + h * y[3]) * v + y[0]) / w)
        }
    }
    /// Photo : feuille détectée, perspective corrigée, ombres atténuées ; puis page remise à l'endroit.
    static func affiner(_ g0: CGImage) -> CGImage { redresser(g0, nil).0 }
    static func redresser(_ g0: CGImage, _ connue: Geometrie?) -> (CGImage, Geometrie) {
        var g = g0, geo = connue ?? Geometrie()
        if connue == nil {
            let r = VNDetectDocumentSegmentationRequest()
            try? VNImageRequestHandler(cgImage: g, options: [:]).perform([r])
            if let q = r.results?.first, q.confidence > 0.85 {
                let pts = [q.topLeft, q.topRight, q.bottomRight, q.bottomLeft]
                var aire: CGFloat = 0; for i in 0..<4 { let a = pts[i], b = pts[(i + 1) % 4]; aire += a.x * b.y - b.x * a.y }
                aire = abs(aire) / 2
                if aire > 0.25 && aire < 0.96 { geo.coins = pts }
            }
        }
        if let q = geo.coins {
            let W = CGFloat(g.width), H = CGFloat(g.height)
            func v(_ p: CGPoint) -> CIVector { CIVector(x: p.x * W, y: p.y * H) }
            let out = CIImage(cgImage: g).applyingFilter("CIPerspectiveCorrection", parameters: ["inputTopLeft": v(q[0]), "inputTopRight": v(q[1]), "inputBottomRight": v(q[2]), "inputBottomLeft": v(q[3])])
            if let c = cg(out) { g = c }
            // éclairage inégal d'une photo : l'image est divisée par son fond flou
            let i = CIImage(cgImage: g), s = Double(max(g.width, g.height)) / 40
            let fond = i.clampedToExtent().applyingFilter("CIGaussianBlur", parameters: ["inputRadius": s]).cropped(to: i.extent)
            if s > 1, let c = cg(fond.applyingFilter("CIDivideBlendMode", parameters: ["inputBackgroundImage": i]).cropped(to: i.extent)), moyenne(c) > 0.55 { g = c }
        }
        if connue == nil { geo.sens = sens(g) }
        return (tourner(g, geo.sens), geo)
    }
    /// Écart moyen entre deux images filmées : une main ou une feuille déplacée le fait monter.
    private static func ecart(_ a: CGImage, _ b: CGImage) -> Double {
        guard a.width == b.width, a.height == b.height else { return 1 }
        let x = CIImage(cgImage: reduire(a, 480)), y = CIImage(cgImage: reduire(b, 480))
        guard let d = cg(x.applyingFilter("CIDifferenceBlendMode", parameters: ["inputBackgroundImage": y]).cropped(to: x.extent)) else { return 1 }
        return moyenne(d)
    }

    // MARK: Lecture en direct (Desk View)

    struct Case { var jour: String; var debut: String; var p: [CGPoint] }
    /// Une feuille filmée : image, page redressée, lecture cumulée, et cases replacées sur l'image filmée.
    struct Direct { var brut: CGImage; var page: CGImage; var geo: Geometrie; var lecture: Lecture; var cases: [Case]; var lectures = 1; var largeur = 0; var bouge = false }

    /// Tant que la feuille ne bouge pas, chaque nouvelle image s'ajoute à la lecture ; dès qu'elle bouge, on recommence.
    static func direct(_ g: CGImage, avant: Direct?, cycle: String) -> Direct {
        if var a = avant, ecart(g, a.brut) < 0.03 {
            guard a.lectures < 4 else { return a }
            let (p, _) = redresser(g, a.geo); let n = a.lectures + 1
            let l = lire(p, cycle: cycle, avec: a.lecture.mots, lectures: n)
            guard l.grille || !a.lecture.grille else { a.lectures = n; return a }
            a.lecture = l; a.page = p; a.lectures = n; a.cases = placer(l, a.geo); return a
        }
        let (p, geo) = redresser(g, nil), l = lire(p, cycle: cycle)
        var d = Direct(brut: g, page: p, geo: geo, lecture: l, cases: placer(l, geo)); d.bouge = avant != nil
        if let q = points(call(["op": "zones", "mots": l.mots])["grille"]) { d.largeur = Int((q[1].x - q[0].x) * CGFloat(p.width)) }
        return d
    }
    private static func placer(_ l: Lecture, _ geo: Geometrie) -> [Case] {
        (call(["op": "zones", "mots": l.mots])["cases"] as? [[String: Any]] ?? []).compactMap { c in
            guard let p = points(c["p"]) else { return nil }
            return Case(jour: c["jour"] as? String ?? "", debut: c["debut"] as? String ?? "", p: p.map(geo.brut))
        }
    }
'''+s[j:]
s=r(s,"static func lire(_ g: CGImage, cycle: String) -> Lecture {","static func lire(_ g: CGImage, cycle: String, avec: [[String: Any]] = [], lectures: Int = 1) -> Lecture {")
s=r(s,'''        l.mots = passe(g, ["en-US", "fr-FR"], u) + passe(g, ["ar-SA"], u)
''','''        l.mots = avec + passe(g, ["en-US", "fr-FR"], u) + passe(g, ["ar-SA"], u); l.lectures = lectures
''')
s=r(s,"var textes: [String] = [] }","var textes: [String] = []; var lectures = 1 }")
s=r(s,'var o: [String: Any] = ["cycle": cycle]; if let','var o: [String: Any] = ["cycle": cycle, "lectures": l.lectures]; if let')
W(p,s)
p='Views/Teachers/ScanServiceView.swift'; s=F(p)
s=r(s,"var deja = false }\n","var deja = false; var directe: ScanTS.Lecture? = nil }\n")
s=r(s,"let (g, l0): (CGImage, ScanTS.Lecture) = await Task.detached(priority: .userInitiated) { let g","let directe = pages[i].directe\n                let (g, l0): (CGImage, ScanTS.Lecture) = await Task.detached(priority: .userInitiated) { if let d = directe { return (img, d) }; let g")
s=r(s,"    func arreter() {","""    /// Feuille lue en direct par la caméra : gardée avec sa lecture.
    func garder(_ d: ScanTS.Direct) {
        if !dossiers.isEmpty && dossiers.allSatisfy(\\.enregistre) { pages = []; dossiers = [] }
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "HHmmss"
        pages.append(ScanPage(image: d.page, source: "desk-view-\\(f.string(from: Date())).jpg", directe: d.lecture))
    }
    func proprietaire(_ l: ScanTS.Lecture) async -> String {
        let tx = l.textes, liste = ens, etab = etabId
        let q = await Task.detached { ScanTS.call(["op": "reconnaitre", "textes": tx, "ens": liste, "ctx": ["etablissementId": etab]])["ens"] as? [String: Any] ?? [:] }.value
        return q["id"] as? String ?? ""
    }
    func arreter() {""")
s=r(s,"    @State private var pageEntiere = false\n","    @State private var pageEntiere = false\n    @State private var direct = false\n    @State private var liste = false\n")
s=r(s,"            if m.dossiers.isEmpty { accueil } else {","            if direct { ScanDirectView(m: m) { direct = false; if !m.pages.isEmpty { m.lire() } } }\n            else if m.dossiers.isEmpty { accueil } else {")
s=r(s,"            Button { CameraCaptureWindow.open(.scan)","            Button { direct.toggle() } label: { Label(direct ? \"Fermer la caméra\" : \"Desk View en direct\", systemImage: \"camera.metering.matrix\") }.help(\"La feuille est filmée, lue en direct et reportée dans la grille\")\n            Button { CameraCaptureWindow.open(.scan)")
s=r(s,"            if !m.pages.isEmpty {\n","            if !m.pages.isEmpty && !direct {\n")
a="                    ForEach($m.dossiers[i].lignes) { $l in\n"; b="                    Button { var n = m.dossiers[i].lignes.last ?? ScanLigne()"
i=s.index(a); j=s.index(b); k=s.index("\n",j)+1
s=s[:i]+"                    GrilleSeances(lignes: $m.dossiers[i].lignes)\n                    DisclosureGroup(\"Liste détaillée des séances\", isExpanded: $liste) { VStack(alignment: .leading, spacing: 6) {\n"+s[i:k]+"                    }.padding(.top, 6) }\n"+s[k:]
s+='''
// MARK: - Emploi du temps graphique (jours × heures)

/// Grille de la semaine : vert, lecture sûre ; orange, à vérifier. Un clic ouvre la séance, un clic dans le vide en ajoute une.
struct GrilleSeances: View {
    @Binding var lignes: [ScanLigne]
    var modifiable = true
    @State private var ouverte: UUID? = nil
    private static func mn(_ s: String) -> Int? { let p = s.split(whereSeparator: { ":hH.".contains($0) }).map { Int($0) }; guard let h = p.first ?? nil else { return nil }; return h * 60 + (p.count > 1 ? (p[1] ?? 0) : 0) }
    private static func hm(_ m: Int) -> String { String(format: "%02d:%02d", m / 60, m % 60) }

    /// Axe des heures : matin et après-midi, la pause de midi est resserrée.
    private struct Axe {
        var a = 480, b = 720, c = 840, d = 1080; let pause = 18.0
        init(_ l: [ScanLigne]) {
            for x in l { guard let u = GrilleSeances.mn(x.debut), let v = GrilleSeances.mn(x.fin), v > u, u >= 360, v <= 1320 else { continue }
                if u < 780 { a = min(a, u); b = max(b, min(v, 810)) } else { c = min(c, u); d = max(d, v) } }
            if l.contains(where: { GrilleSeances.mn($0.debut) == 510 }) && !l.contains(where: { GrilleSeances.mn($0.debut) == 480 }) { a = 510; b = max(b, 750) }
            if l.contains(where: { $0.debut.hasSuffix(":30") && (GrilleSeances.mn($0.debut) ?? 0) >= 870 }) && !l.contains(where: { $0.debut.hasSuffix(":00") && (GrilleSeances.mn($0.debut) ?? 0) >= 840 }) { c = 870; d = max(d, 1110) }
        }
        var total: Double { Double(b - a + d - c) + pause }
        func x(_ m: Int) -> Double { m <= b ? Double(m - a) / total : (Double(b - a) + pause + Double(max(m, c) - c)) / total }
        var heures: [Int] { stride(from: a, to: b, by: 60).map { $0 } + stride(from: c, to: d, by: 60).map { $0 } }
    }
    private let tete = 24.0, jourL = 78.0, h = 46.0

    var body: some View {
        let ax = Axe(lignes)
        GeometryReader { g in
            let L = max(100, g.size.width - jourL)
            ZStack(alignment: .topLeading) {
                ForEach(Array(Ref.JOURS.prefix(6).enumerated()), id: \\.offset) { j, n in
                    Text(n).font(.callout.weight(.medium)).frame(width: jourL - 8, height: h, alignment: .leading).offset(x: 4, y: tete + Double(j) * h)
                }
                ForEach(ax.heures, id: \\.self) { t in
                    let w = (ax.x(t + 60) - ax.x(t)) * L, x = jourL + ax.x(t) * L
                    Text(Self.hm(t)).font(.caption.monospacedDigit()).foregroundStyle(.secondary).frame(width: w, height: tete, alignment: .leading).offset(x: x)
                    ForEach(0..<6, id: \\.self) { j in
                        Rectangle().fill(Color.primary.opacity(j % 2 == 0 ? 0.035 : 0.06)).overlay(Rectangle().strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.5))
                            .contentShape(Rectangle()).onTapGesture { if modifiable { ajouter(j, t) } }
                            .frame(width: w, height: h).offset(x: x, y: tete + Double(j) * h)
                    }
                }
                ForEach($lignes) { $l in
                    if let j = Ref.JOURS.firstIndex(of: l.jour), j < 6, let u = Self.mn(l.debut), let v = Self.mn(l.fin), v > u {
                        let x = jourL + ax.x(u) * L, w = max(24, (ax.x(v) - ax.x(u)) * L), double = conflit(l)
                        let c: Color = double ? .red : l.sur && !l.classe.isEmpty ? .green : .orange
                        VStack(spacing: 1) {
                            Text(l.classe.isEmpty ? "?" : l.classe).font(.callout.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.6)
                            if !l.salle.isEmpty { Text(l.salle).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
                        }
                        .padding(.horizontal, 4).frame(width: w - 3, height: h - 4)
                        .background(RoundedRectangle(cornerRadius: 7).fill(c.opacity(0.2)))
                        .overlay(RoundedRectangle(cornerRadius: 7).strokeBorder(c, style: StrokeStyle(lineWidth: 1.4, dash: l.sur ? [] : [5, 3])))
                        .contentShape(Rectangle()).onTapGesture { if modifiable { ouverte = l.id } }
                        .help(double ? "Deux séances au même moment" : l.sur ? "Lecture sûre" : "À vérifier")
                        .popover(isPresented: Binding(get: { ouverte == l.id }, set: { if !$0 { ouverte = nil } })) { fiche($l) }
                        .offset(x: x + 1.5, y: tete + Double(j) * h + 2)
                        .accessibilityLabel("\\(l.jour) \\(l.debut) \\(l.classe) \\(l.sur ? "" : "à vérifier")")
                    }
                }
            }
        }
        .frame(height: tete + 6 * h)
    }
    private func conflit(_ l: ScanLigne) -> Bool {
        guard let a = Self.mn(l.debut), let b = Self.mn(l.fin) else { return false }
        return lignes.contains { $0.id != l.id && $0.jour == l.jour && (Self.mn($0.debut) ?? 0) < b && (Self.mn($0.fin) ?? 0) > a }
    }
    private func ajouter(_ j: Int, _ t: Int) {
        let n = ScanLigne(jour: Ref.JOURS[j], debut: Self.hm(t), fin: Self.hm(t + 60), classe: "", salle: "", sur: true)
        lignes.append(n); DispatchQueue.main.async { ouverte = n.id }
    }
    private func fiche(_ l: Binding<ScanLigne>) -> some View {
        let noms = lignes.map(\\.classe).filter { !$0.isEmpty }.uniqued().sorted()
        return VStack(alignment: .leading, spacing: 9) {
            HStack { TextField("Classe", text: l.classe).textFieldStyle(.roundedBorder).frame(width: 150)
                Menu("Classes") { ForEach(noms, id: \\.self) { n in Button(n) { l.wrappedValue.classe = n; l.wrappedValue.sur = true } } ; Button("Soutien") { l.wrappedValue.classe = "Soutien"; l.wrappedValue.sur = true } }.fixedSize() }
            HStack { Picker("", selection: l.jour) { ForEach(Ref.JOURS, id: \\.self) { Text($0).tag($0) } }.labelsHidden().frame(width: 110)
                TextField("Début", text: l.debut).textFieldStyle(.roundedBorder).frame(width: 60); Text("–"); TextField("Fin", text: l.fin).textFieldStyle(.roundedBorder).frame(width: 60) }
            HStack { TextField("Salle", text: l.salle).textFieldStyle(.roundedBorder).frame(width: 90); Toggle("Vérifié", isOn: l.sur) }
            HStack { Button("Retirer", role: .destructive) { let id = l.wrappedValue.id; ouverte = nil; DispatchQueue.main.async { lignes.removeAll { $0.id == id } } }
                Spacer(); Button("Confirmer") { l.wrappedValue.sur = true; ouverte = nil }.buttonStyle(.borderedProminent).keyboardShortcut(.defaultAction) }
        }.padding(12).frame(width: 270)
    }
}

// MARK: - Desk View en direct : la feuille filmée et la grille qui se remplit

struct ScanDirectView: View {
    @Bindable var m: ScanModel
    let fin: () -> Void
    @StateObject private var cam = CarnetCamera()
    @State private var vue: ScanTS.Direct? = nil
    @State private var lignes: [ScanLigne] = []
    @State private var qui = ""
    @State private var lecture = false
    @State private var gardee = false

    var body: some View {
        HSplitView {
            VStack(spacing: 8) {
                HStack {
                    Picker("Caméra", selection: Binding(get: { cam.cameraID ?? "" }, set: { cam.choisir($0) })) { ForEach(cam.cameras, id: \\.uniqueID) { Text($0.localizedName).tag($0.uniqueID) } }.frame(maxWidth: 250)
                    Toggle("Vue du bureau", isOn: Binding(get: { cam.vueBureau }, set: { cam.basculerBureau($0) })).toggleStyle(.button).disabled(!cam.vueBureauDispo)
                    Button { cam.pivoter(); vue = nil } label: { Image(systemName: "rotate.right") }.help("Pivoter de 90°")
                    Spacer(); Text(cam.definition).font(.caption).foregroundStyle(.secondary)
                }
                ZStack {
                    Color.black
                    ApercuCamera(camera: cam)
                    dessin
                    switch cam.etat {
                    case .demarrage: ProgressView("Ouverture de la caméra…").tint(.white).foregroundStyle(.white)
                    case .refus: Text("Accès à la caméra refusé.\\nRéglages Système ▸ Confidentialité et sécurité ▸ Caméra ▸ Carnet d'Inspection.").multilineTextAlignment(.center).foregroundStyle(.white).padding()
                    case .echec(let t): Text(t).foregroundStyle(.white).padding()
                    default: EmptyView()
                    }
                }.clipShape(RoundedRectangle(cornerRadius: 10)).frame(minWidth: 420, minHeight: 320)
                if !cam.vueBureauDispo { Text("Desk View demande un iPhone utilisé comme caméra (approchez-le, même identifiant Apple). La caméra du Mac fonctionne aussi, feuille tenue face à elle.").font(.caption).foregroundStyle(.orange) }
            }.padding(10).frame(minWidth: 440, idealWidth: 560)
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Image(systemName: icone).foregroundStyle(couleur); Text(message).font(.callout); Spacer()
                    if lecture { ProgressView().controlSize(.small) }
                }
                if let e = Store.shared.byId("enseignants", m.ctx.ensId.or(qui)) { Label(e.s("nom"), systemImage: "person.crop.circle").font(.headline) }
                GrilleSeances(lignes: $lignes, modifiable: false)
                if !lignes.isEmpty { Text("\\(lignes.count) séance(s) lue(s), \\(lignes.filter { !$0.sur }.count) à vérifier. Vous pourrez tout corriger à l'étape suivante.").font(.caption).foregroundStyle(.secondary) }
                Spacer()
                HStack {
                    if !m.pages.isEmpty { Text("\\(m.pages.count) page(s) gardée(s)").font(.callout).foregroundStyle(.secondary) }
                    Spacer()
                    Button { if let v = vue { m.garder(v); gardee = true } } label: { Label(gardee ? "Page gardée" : "Garder cette page", systemImage: gardee ? "checkmark" : "plus.rectangle.on.rectangle") }
                        .disabled(vue == nil || gardee).keyboardShortcut(.space, modifiers: [])
                    Button { if let v = vue, !gardee, m.pages.isEmpty || v.lecture.grille { m.garder(v) }; fin() } label: { Label("Relire et enregistrer", systemImage: "checkmark.seal") }
                        .buttonStyle(.borderedProminent).disabled(m.pages.isEmpty && vue == nil)
                }
            }.padding(12).frame(minWidth: 460)
        }
        .onAppear { cam.pleineDefinition = true; cam.demarrer(bureau: true) }
        .onDisappear { cam.arreter() }
        .task { await boucle() }
    }

    private var message: String {
        guard let v = vue else { return cam.etat == .marche ? "Posez la feuille à plat : la lecture commence d'elle-même." : "Caméra en attente." }
        if gardee { return "Page gardée. Posez la page suivante." }
        if !v.lecture.grille { return "Pas de tableau des séances sur cette vue. Approchez la feuille, ou gardez la page si c'est l'autre côté." }
        if v.largeur > 0 && v.largeur < 850 { return "Tableau trouvé, mais petit : approchez la feuille pour une lecture plus sûre." }
        return v.lectures < 4 ? "Tableau lu. Ne bougez pas : la lecture se précise (\\(v.lectures) sur 4)." : "Lecture stabilisée : vous pouvez la garder."
    }
    private var icone: String { vue?.lecture.grille == true ? (vue!.lectures >= 4 ? "checkmark.circle.fill" : "viewfinder.circle") : "viewfinder" }
    private var couleur: Color { vue?.lecture.grille == true ? .green : .orange }

    /// Cases et classes lues, dessinées sur la feuille filmée.
    private var dessin: some View {
        GeometryReader { geo in
            Canvas { c, s in
                guard let v = vue, !gardee else { return }
                let W = Double(v.brut.width), H = Double(v.brut.height), k = min(s.width / W, s.height / H), ox = (s.width - W * k) / 2, oy = (s.height - H * k) / 2
                func P(_ p: CGPoint) -> CGPoint { CGPoint(x: ox + p.x * W * k, y: oy + p.y * H * k) }
                var par: [String: ScanLigne] = [:]
                for l in lignes { let a = mn(l.debut), b = mn(l.fin); for t in stride(from: a, to: b, by: 60) { par[l.jour + "\\(t)"] = l } }
                for x in v.cases {
                    var t = Path(); t.addLines(x.p.map(P)); t.closeSubpath()
                    guard let l = par[x.jour + "\\(mn(x.debut))"] else { c.stroke(t, with: .color(.white.opacity(0.28)), lineWidth: 0.6); continue }
                    let col: Color = l.sur ? .green : .orange
                    c.fill(t, with: .color(col.opacity(0.24))); c.stroke(t, with: .color(col), lineWidth: 1.4)
                    let q = x.p.map(P), cx = q.map(\\.x).reduce(0, +) / 4, cy = q.map(\\.y).reduce(0, +) / 4, lar = abs(q[1].x - q[0].x) + abs(q[1].y - q[0].y)
                    let r = c.resolve(Text(l.classe.isEmpty ? "?" : l.classe).font(.system(size: max(8, min(13, lar / 6)), weight: .bold)).foregroundStyle(.white)), z = r.measure(in: s)
                    c.fill(Path(roundedRect: CGRect(x: cx - z.width / 2 - 3, y: cy - z.height / 2 - 1, width: z.width + 6, height: z.height + 2), cornerRadius: 4), with: .color(col.opacity(0.85)))
                    c.draw(r, at: CGPoint(x: cx, y: cy))
                }
            }
        }.allowsHitTesting(false)
    }
    private func mn(_ s: String) -> Int { let p = s.split(separator: ":").map { Int($0) ?? 0 }; return p.isEmpty ? 0 : p[0] * 60 + (p.count > 1 ? p[1] : 0) }

    private func boucle() async {
        while !Task.isCancelled {
            guard cam.etat == .marche else { try? await Task.sleep(for: .milliseconds(300)); continue }
            let img: CGImage? = await withCheckedContinuation { c in cam.photoNette { c.resume(returning: $0) } }
            guard let img, !Task.isCancelled else { try? await Task.sleep(for: .milliseconds(300)); continue }
            let avant = vue, cyc = m.cycle(m.ctx.ensId.or(qui)); lecture = avant == nil || avant!.lectures < 4
            let d = await Task.detached(priority: .userInitiated) { ScanTS.direct(img, avant: avant, cycle: cyc) }.value
            if Task.isCancelled { return }
            lecture = false
            if avant == nil || d.bouge { gardee = false; qui = "" }
            if avant == nil || d.bouge || d.lectures != avant!.lectures {
                var x = ScanDossier(page: nil, pages: [], ensId: "", ensSur: false, lignes: [], alertes: []); m.remplir(&x, d.lecture.fiche); lignes = x.lignes
                if m.ctx.ensId.isEmpty { qui = await m.proprietaire(d.lecture) }
            }
            var n = d; n.bouge = false; vue = n
            try? await Task.sleep(for: .milliseconds(n.lectures >= 4 ? 700 : 100))
        }
    }
}
'''
W(p,s)
print('direct ok')

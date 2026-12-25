import re,sys
p='Views/CameraCapture.swift'; s=open(p,encoding='utf8').read()
def r(a,b,n=1):
    global s
    assert s.count(a)>=1,(a[:70],s.count(a)); s=s.replace(a,b) if n==0 else s.replace(a,b,n)
r("case avatar, signature, cachet, piece","case avatar, signature, cachet, piece, scan")
r("""        case .piece: "Photo d'un document"
""","""        case .piece: "Photo d'un document"; case .scan: "Scanner un tableau de service"
""")
r("""cadrez-le bien, puis touchez « Prendre la photo »."
""","""cadrez-le bien, puis touchez « Prendre la photo »."
        case .scan: "Posez la feuille bien à plat et approchez-la : le tableau des séances doit remplir l'image. Retirez vos mains (ombre), ne bougez plus, puis touchez « Prendre la photo ». Le sens de la feuille n'a pas d'importance."
""")
r("    @Published var rotation = 0\n","""    @Published var rotation = 0
    @Published private(set) var definition = ""
    /// Documents : la caméra est réglée sur sa plus grande définition.
    var pleineDefinition = false
    private var rafale: [CGImage]?
    private var finRafale: (([CGImage]) -> Void)?
""")
r("                self.session.addInput(entree)\n","""                self.session.addInput(entree)
                // sur macOS, le verrou doit être gardé jusqu'au démarrage, sinon la session reprend son format par défaut
                var verrouille = false
                if self.pleineDefinition, let f = Self.meilleurFormat(d), (try? d.lockForConfiguration()) != nil {
                    verrouille = true; d.activeFormat = f
                }
                defer { if verrouille { d.unlockForConfiguration() } }
""")
r("""    func captureOutput(_ output""","""    /// Plus grande image proposée par la caméra (15 images/s au moins).
    private static func meilleurFormat(_ d: AVCaptureDevice) -> AVCaptureDevice.Format? {
        func aire(_ f: AVCaptureDevice.Format) -> Int { let t = CMVideoFormatDescriptionGetDimensions(f.formatDescription); return Int(t.width) * Int(t.height) }
        return d.formats.filter { $0.videoSupportedFrameRateRanges.contains { $0.maxFrameRate >= 14 } }.max { aire($0) < aire($1) }
    }

    func captureOutput(_ output""")
r("        verrou.withLock { derniere = i }\n","""        verrou.withLock { derniere = i }
        let t = "\\(CVPixelBufferGetWidth(pb)) × \\(CVPixelBufferGetHeight(pb))"
        if t != derniereTaille { derniereTaille = t; DispatchQueue.main.async { self.definition = t } }
        if rafale != nil, let g = ctx.createCGImage(i, from: i.extent) {
            rafale!.append(g)
            if rafale!.count >= 10, let f = finRafale { let l = rafale!; rafale = nil; finRafale = nil; DispatchQueue.global(qos: .userInitiated).async { f(l) } }
        }
""")
r("""    /// Dernière image, tournée comme l'aperçu.""","""    private var derniereTaille = ""

    /// Document : rafale de dix images. La plus nette sert de référence ; celles prises sans bouger sont
    /// moyennées avec elle, ce qui efface le grain et fait ressortir les traits fins.
    func photoNette(_ fini: @escaping (CGImage?) -> Void) {
        let rot = rotation
        fileImages.async {
            self.rafale = []
            self.finRafale = { l in let g = Self.composer(l, rot); DispatchQueue.main.async { fini(g) } }
        }
        // caméra lente ou arrêtée : on prend ce qui est arrivé
        fileImages.asyncAfter(deadline: .now() + 2.5) {
            guard let f = self.finRafale else { return }
            let l = self.rafale ?? []; self.rafale = nil; self.finRafale = nil
            DispatchQueue.global(qos: .userInitiated).async { f(l) }
        }
    }
    private static let calcul = CIContext()
    private static func moyenne(_ i: CIImage) -> Double {
        let o = i.applyingFilter("CIAreaAverage", parameters: [kCIInputExtentKey: CIVector(cgRect: i.extent)])
        var p = [Float](repeating: 0, count: 4)
        calcul.render(o, toBitmap: &p, rowBytes: 16, bounds: CGRect(x: 0, y: 0, width: 1, height: 1), format: .RGBAf, colorSpace: nil)
        return Double(p[0] + p[1] + p[2]) / 3
    }
    static func composer(_ l: [CGImage], _ rotation: Int) -> CGImage? {
        guard !l.isEmpty else { return nil }
        let im = l.map { CIImage(cgImage: $0) }
        let nettete = im.map { moyenne($0.applyingFilter("CIEdges", parameters: ["inputIntensity": 1.0]).cropped(to: $0.extent)) }
        let k = nettete.indices.max { nettete[$0] < nettete[$1] }!
        var o = im[k], n = 1.0
        for i in im.indices where i != k && nettete[i] > nettete[k] * 0.9 {
            let d = moyenne(im[i].applyingFilter("CIDifferenceBlendMode", parameters: ["inputBackgroundImage": im[k]]))
            guard d < 0.02 else { continue }
            n += 1
            o = o.applyingFilter("CIDissolveTransition", parameters: ["inputTargetImage": im[i], "inputTime": 1 / n]).cropped(to: im[k].extent)
        }
        switch rotation { case 90: o = o.oriented(.right); case 180: o = o.oriented(.down); case 270: o = o.oriented(.left); default: break }
        return calcul.createCGImage(o, from: o.extent.integral)
    }

    /// Dernière image, tournée comme l'aperçu.""")
r("""    @State private var dy = 0.0
""","""    @State private var dy = 0.0
    @State private var enPrise = false
    @State private var pages = 0
    @State private var avis: (texte: String, bon: Bool)? = nil
""")
r("            if kind.document && !cam.vueBureauDispo","""            if kind == .scan, prise != nil {
                if let a = avis { Label(a.texte, systemImage: a.bon ? "checkmark.seal.fill" : "exclamationmark.triangle.fill").font(.callout).foregroundStyle(a.bon ? .green : .orange) }
                else { HStack(spacing: 6) { ProgressView().controlSize(.small); Text("Vérification de la lisibilité…").font(.callout).foregroundStyle(.secondary) } }
            }
            if kind.document && !cam.vueBureauDispo""")
r("""                Button("Annuler") { cam.arreter(); dismiss() }.keyboardShortcut(.cancelAction)
                Spacer()
""","""                Button(pages > 0 ? "Terminer" : "Annuler") { cam.arreter(); dismiss() }.keyboardShortcut(.cancelAction)
                if pages > 0 { Text("\\(pages) page(s) ajoutée(s)").font(.callout).foregroundStyle(.secondary) }
                Spacer()
                if prise == nil && kind.document && !cam.definition.isEmpty { Text(cam.definition).font(.caption).foregroundStyle(.secondary).help("Définition de la caméra") }
""")
r("Button { prise = cam.photo() } label: { Label(\"Prendre la photo\", systemImage: \"camera.shutter.button\") }","Button { prendre() } label: { Label(enPrise ? \"Ne bougez plus…\" : (pages > 0 ? \"Page suivante\" : \"Prendre la photo\"), systemImage: \"camera.shutter.button\") }")
r(".disabled(cam.etat != .marche)",".disabled(cam.etat != .marche || enPrise)")
r("""                    Button("Enregistrer") { enregistrer() }.buttonStyle""","""                    Button(kind == .scan ? "Ajouter cette page" : "Enregistrer") { enregistrer() }.buttonStyle""")
r("        .onAppear { cam.demarrer(bureau: kind.document) }","        .onAppear { cam.pleineDefinition = kind.document; cam.demarrer(bureau: kind.document) }")
r("    private func enregistrer() {","""    private func prendre() {
        guard kind.document else { prise = cam.photo(); return }
        enPrise = true; avis = nil
        cam.photoNette { g in
            enPrise = false; prise = g ?? cam.photo()
            guard kind == .scan, let p = prise else { return }
            Task.detached(priority: .userInitiated) {
                let v = ScanTS.lisibilite(p)
                await MainActor.run { if prise === p { avis = v } }
            }
        }
    }
    private func enregistrer() {""")
r("""        case .piece:
            data = Detourage.jpegUnder(r, limit: 1_500_000)""","""        case .piece, .scan:
            data = kind == .scan ? NSBitmapImageRep(cgImage: r).representation(using: .jpeg, properties: [.compressionFactor: 0.95]) : Detourage.jpegUnder(r, limit: 1_500_000)""")
r("onSave(url); cam.arreter(); dismiss() }","onSave(url); if kind == .scan { pages += 1; prise = nil; avis = nil } else { cam.arreter(); dismiss() } }")
open(p,'w',encoding='utf8').write(s)
p='Views/Teachers/ScanServiceView.swift'; s=open(p,encoding='utf8').read()
r("CameraCaptureWindow.open(.piece) { u in m.ajouter([u])","CameraCaptureWindow.open(.scan) { u in m.ajouter([u])")
open(p,'w',encoding='utf8').write(s)
p='Services/ScanTS.swift'; s=open(p,encoding='utf8').read()
r("    static func relire(_ l: inout Lecture","""    /// Contrôle immédiat d'une photo : le tableau des séances est-il trouvé, et assez grand pour être lu ?
    static func lisibilite(_ g0: CGImage) -> (texte: String, bon: Bool) {
        let g = affiner(g0), u = CGRect(x: 0, y: 0, width: 1, height: 1)
        let m = passe(g, ["en-US", "fr-FR"], u) + passe(g, ["ar-SA"], u)
        if let q = points(call(["op": "zones", "mots": m])["grille"]) {
            let l = Int((q[1].x - q[0].x) * CGFloat(g.width))
            return l >= 1000 ? ("Tableau des séances trouvé, image nette : vous pouvez l'ajouter.", true)
                : ("Tableau trouvé, mais petit (\\(l) points de large) : approchez la feuille et reprenez, la lecture sera plus sûre.", false)
        }
        return m.count < 8 ? ("Texte à peine lisible : plus de lumière, feuille à plat et plus proche.", false)
            : ("Pas de tableau des séances reconnu. Si c'est l'autre côté de la feuille, ajoutez la page ; sinon, approchez-la et reprenez.", false)
    }
    static func relire(_ l: inout Lecture""")
open(p,'w',encoding='utf8').write(s)
print('ok')

import os
p='Services/ScanTS.swift'; s=open(p,encoding='utf8').read()
def r(a,b):
    global s
    assert s.count(a)==1,(s.count(a),a[:80]); s=s.replace(a,b,1)
r("var lectures = 1; var double = false }","var lectures = 1; var double = false; var cases: [Case] = [] }")
r("        relire(&l, tableau: nil, cycle: cycle)\n        return l\n    }","        else if let t = parLesLignes(g, l.mots) { l.mots = t.mots; l.extrait = t.plat; l.cases = t.cases; l.textes += t.mots.compactMap { ($0[\"t\"] as? [String])?.first }; l.note = t.note }\n        relire(&l, tableau: nil, cycle: cycle)\n        return l\n    }")
r("var cases: [Case] = [] }","var cases: [Case] = []; var note = \"\" }")
r("        l.fiche = r[\"fiche\"] as? [String: Any] ?? [:]\n","        l.fiche = r[\"fiche\"] as? [String: Any] ?? [:]\n        if !l.note.isEmpty { l.fiche[\"alertes\"] = ((l.fiche[\"alertes\"] as? [String]) ?? []) + [l.note] }\n")
r("    private static func placer(_ l: Lecture, _ geo: Geometrie) -> [Case] {\n","    private static func placer(_ l: Lecture, _ geo: Geometrie) -> [Case] {\n        if !l.cases.isEmpty { return l.cases.map { Case(jour: $0.jour, debut: $0.debut, p: $0.p.map(geo.brut)) } }\n")
r("        return m.count < 8 ? (\"Texte à peine lisible","        if m.count >= 5, parLesLignes(g, m) != nil { return (\"Tableau des séances trouvé par ses lignes : vous pouvez l'ajouter.\", true) }\n        return m.count < 8 ? (\"Texte à peine lisible")
i=s.rindex("}")
s=s[:i]+'''
    // MARK: Tableau retrouvé par ses lignes tracées (jours ou heures illisibles, feuille pliée)

    /// Le tableau est remis à plat case par case ; les jours et les heures y sont réécrits proprement avant la lecture.
    static func parLesLignes(_ g: CGImage, _ motsPage: [[String: Any]]) -> (mots: [[String: Any]], plat: CGImage, cases: [Case], note: String)? {
        guard let im = Gris(g, cote: 1500) else { return nil }
        let cands = Lignes.trouver(im); guard !cands.isEmpty else { return nil }
        // heures lues sur la page, par position
        let tx = motsPage.map { ($0["t"] as? [String]) ?? [] }
        let plages = call(["op": "plages", "textes": tx.map { $0.first ?? "" }])["plages"] as? [Int] ?? []
        var heures: [(x: Double, y: Double, a: Int)] = []
        for (k, m) in motsPage.enumerated() where k < plages.count && plages[k] >= 0 {
            heures.append((((m["x"] as? Double ?? 0) + (m["w"] as? Double ?? 0) / 2) * Double(im.w), ((m["y"] as? Double ?? 0) + (m["h"] as? Double ?? 0) / 2) * Double(im.h), plages[k]))
        }
        let modeles: [[Int]] = [[480, 540, 600, 660, 840, 900, 960, 1020], [510, 570, 630, 690, 870, 930, 990, 1050], [510, 570, 630, 690, 840, 900, 960, 1020]]
        var choix: (sc: Double, c: Lignes.Grille, o: Int, heures: [Int], rtl: Bool, lues: Int)?
        for c in cands {
            let n = c.traits.count - 1; guard n >= 8 else { continue }
            let sup = c.lignes.count - 7   // rang de la première ligne sous l'en-tête
            func rangX(_ x: Double, _ y: Double) -> Int? {   // colonne d'un point
                let r = min(max(0, sup), c.lignes.count - 1); for k in 0..<n where x >= c.traits[k][r] && x < c.traits[k + 1][r] { return k }; return nil }
            var tete: [Int: Int] = [:]
            for h in heures { let ix = min(max(Int(h.x), 0), im.w - 1), bas = c.lignes[sup][ix], dj = c.lignes[sup + 1][ix] - bas
                if h.y < bas + dj * 0.15 && h.y > bas - dj * 1.5, let k = rangX(h.x, h.y) { tete[k] = h.a } }
            for o in 0...(n - 8) {
                let lar = (0..<8).map { c.traits[o + $0 + 1][sup] - c.traits[o + $0][sup] }, moy = lar.reduce(0, +) / 8
                let irr = lar.map { abs($0 - moy) / moy }.reduce(0, +) / 8
                let force = Double((o...(o + 8)).map { c.force[$0] }.reduce(0, +)) / 9
                for (mi, M) in modeles.enumerated() { for rtl in [true, false] {
                    let H = rtl ? Array(M.reversed()) : M; var ok = 0, non = 0
                    for (k, a) in tete { if k >= o && k < o + 8 { if H[k - o] == a { ok += 1 } else { non += 1 } } else { non += 1 } }
                    var sc = Double(ok) * 3 - Double(non) * 2 - irr * 6 + force * 0.6 + c.score * 0.3 - Double(mi) * 0.1 + (rtl ? 0.3 : 0)
                    if rtl ? o + 8 < n : o > 0 { sc += 0.25 }   // place pour la colonne des jours
                    if choix == nil || sc > choix!.sc { choix = (sc, c, o, H, rtl, ok) }
                } }
            }
        }
        guard let q = choix, let plein = Gris(g, cote: 0) else { return nil }
        let c = q.c, o = q.o, sup = c.lignes.count - 7, k = Double(plein.w) / Double(im.w)
        // mise à plat : colonne des jours + 8 heures, bande au-dessus + en-tête + 6 jours
        let cw = 200, ch = 92, lj = 170, W = lj + 8 * cw, H = ch * 8, x0 = q.rtl ? 0 : lj
        var out = [UInt8](repeating: 255, count: W * H)
        func ligne(_ j: Double, _ x: Double) -> Double {   // j = 0 : bas de l'en-tête ; négatif : au-dessus
            let ix = min(max(Int(x), 0), im.w - 1)
            func L(_ r: Int) -> Double { c.lignes[sup + r][ix] }
            if j < 0 { return L(0) + j * (L(1) - L(0)) }
            let a = min(5, Int(j)); return L(a) + (j - Double(a)) * (L(a + 1) - L(a))
        }
        func trait(_ t: Int, _ j: Double) -> Double { let v = c.traits[t], z = j + Double(sup); if z <= 0 { return v[0] + (v[1] - v[0]) * z }; let a = min(v.count - 2, Int(z)); return v[a] + (v[a + 1] - v[a]) * (z - Double(a)) }
        for y in 0..<H { let j = Double(y) / Double(ch) - 2
            for col in 0..<8 { let xa = trait(o + col, j), xb = trait(o + col + 1, j)
                for u in 0..<cw { let x = xa + (xb - xa) * Double(u) / Double(cw), yy = ligne(j, x); out[y * W + x0 + col * cw + u] = plein.lire(x * k, yy * k) } } }
        guard let plat0 = Gris.image(out, W, H) else { return nil }
        // en-tête et jours réécrits
        let joursAr = ["الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"]
        func hm(_ m: Int) -> String { String(format: "%d:%02d", m / 60, m % 60) }
        let xj = q.rtl ? 8 * cw : 0
        guard let b = CGContext(data: nil, width: W, height: H, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return nil }
        b.draw(plat0, in: CGRect(x: 0, y: 0, width: W, height: H))
        let ns = NSGraphicsContext(cgContext: b, flipped: false); NSGraphicsContext.saveGraphicsState(); NSGraphicsContext.current = ns
        func texte(_ t: String, _ r: CGRect) { let a: [NSAttributedString.Key: Any] = [.font: NSFont.systemFont(ofSize: 26, weight: .medium), .foregroundColor: NSColor.black]; let z = (t as NSString).size(withAttributes: a); (t as NSString).draw(at: CGPoint(x: r.midX - z.width / 2, y: r.midY - z.height / 2), withAttributes: a) }
        b.setFillColor(gray: 1, alpha: 1); b.fill(CGRect(x: 0, y: H - 2 * ch, width: W, height: ch)); b.fill(CGRect(x: xj, y: 0, width: lj, height: H - ch))
        b.setStrokeColor(gray: 0, alpha: 1); b.setLineWidth(2)
        for col in 0..<8 { let R = CGRect(x: x0 + col * cw, y: H - 2 * ch, width: cw, height: ch); b.stroke(R); texte("\\(hm(q.heures[col])) - \\(hm(q.heures[col] + 60))", R) }
        for j in 0..<6 { let R = CGRect(x: xj, y: H - (j + 3) * ch, width: lj, height: ch); b.stroke(R); texte(joursAr[j], R) }
        NSGraphicsContext.restoreGraphicsState()
        guard let plat = b.makeImage() else { return nil }
        // lecture des cases, dans les proportions d'une page ordinaire (tableau en bas)
        let u = CGRect(x: 0, y: 0, width: 1, height: 1), T = 0.5, E = 0.32
        var mots: [[String: Any]] = []
        func ajouter(_ l: [[String: Any]]) { for m in l { guard let y = m["y"] as? Double, let h = m["h"] as? Double else { continue }; var v = m; v["y"] = T + y * E; v["h"] = h * E; mots.append(v) } }
        let cor = Gris.renforcer(plat)
        for i in [plat, cor] { ajouter((passe(i, ["en-US", "fr-FR"], u) + passe(i, ["ar-SA"], u)).filter { m in
            let y = (m["y"] as? Double ?? 0) * 8, x = ((m["x"] as? Double ?? 0) + (m["w"] as? Double ?? 0) / 2) * Double(W)
            return !(y > 0.95 && y < 1.8) && !(x > Double(xj) && x < Double(xj + lj)) }) }
        // chaque case lue seule : un petit chiffre isolé échappe à la lecture d'ensemble
        for j in 0..<6 { for col in 0..<8 {
            let R = CGRect(x: Double(x0 + col * cw) / Double(W), y: Double(j + 2) / 8, width: Double(cw) / Double(W), height: 1.0 / 8)
            guard Gris.encre(out, W, x0 + col * cw + 14, (j + 2) * ch + 12, cw - 28, ch - 24) > 0.006 else { continue }
            for i in [plat, cor] { ajouter(passe(i, ["en-US", "fr-FR"], R)) }
        } }
        func fixe(_ t: String, _ x: Double, _ y: Double, _ w: Double) { mots.append(["t": [t], "x": x / Double(W), "y": T + y / Double(H) * E, "w": w / Double(W), "h": 0.014]) }
        for col in 0..<8 { fixe("\\(hm(q.heures[col])) - \\(hm(q.heures[col] + 60))", Double(x0 + col * cw + 20), 1.5 * Double(ch) - 16, Double(cw - 40)) }
        for j in 0..<6 { fixe(joursAr[j], Double(xj + 20), (Double(j) + 2.5) * Double(ch) - 16, Double(lj - 40)) }
        let haut = (0..<8).map { ligne(-1, trait(o + $0, 0)) }.min()! / Double(im.h)
        for m in motsPage { if let y = m["y"] as? Double, let h = m["h"] as? Double, y + h < haut { var v = m; v["y"] = y / max(haut, 0.01) * 0.36; v["h"] = h * 0.36; mots.append(v) } }
        var cases: [Case] = []
        for j in 0..<6 { for col in 0..<8 {
            func P(_ t: Int, _ z: Int) -> CGPoint { let x = trait(t, Double(z)); return CGPoint(x: x / Double(im.w), y: ligne(Double(z), x) / Double(im.h)) }
            cases.append(Case(jour: ["Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi"][j], debut: String(format: "%02d:%02d", q.heures[col] / 60, q.heures[col] % 60), p: [P(o + col, j), P(o + col + 1, j), P(o + col + 1, j + 1), P(o + col, j + 1)]))
        } }
        return (mots, plat, cases, q.lues >= 2 ? "" : "Heures imprimées illisibles : la grille \\(q.heures.contains(480) ? "8 h - 12 h et 14 h - 18 h" : "8 h 30 - 12 h 30 et 14 h 30 - 18 h 30") est supposée, à confirmer.")
    }
}

/// Image en niveaux de gris, papier ramené au blanc.
struct Gris {
    let w: Int, h: Int; var p: [UInt8]
    init?(_ g: CGImage, cote: Int) {
        let k = cote > 0 ? Double(cote) / Double(max(g.width, g.height)) : 1
        w = Int(Double(g.width) * k); h = Int(Double(g.height) * k); p = [UInt8](repeating: 255, count: w * h)
        guard let c = CGContext(data: &p, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return nil }
        c.interpolationQuality = .high; c.draw(g, in: CGRect(x: 0, y: 0, width: w, height: h))
    }
    func lire(_ x: Double, _ y: Double) -> UInt8 {
        guard x >= 0, y >= 0, x < Double(w - 1), y < Double(h - 1) else { return 255 }
        let i = Int(x), j = Int(y), a = x - Double(i), b = y - Double(j), n = j * w + i
        return UInt8((Double(p[n]) * (1 - a) + Double(p[n + 1]) * a) * (1 - b) + (Double(p[n + w]) * (1 - a) + Double(p[n + w + 1]) * a) * b)
    }
    static func image(_ d: [UInt8], _ w: Int, _ h: Int) -> CGImage? {
        guard let q = CGDataProvider(data: Data(d) as CFData) else { return nil }
        return CGImage(width: w, height: h, bitsPerComponent: 8, bitsPerPixel: 8, bytesPerRow: w, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.none.rawValue), provider: q, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
    }
    /// Écriture au crayon foncée et épaissie.
    static func renforcer(_ g: CGImage) -> CGImage {
        guard var i = Gris(g, cote: 0) else { return g }; let w = i.w, h = i.h, s = i.p
        for y in 1..<(h - 1) { for x in 1..<(w - 1) { let n = y * w + x; let m = min(s[n], min(min(s[n - 1], s[n + 1]), min(s[n - w], s[n + w]))); let v = (Double(m) - 110) * 1.9; i.p[n] = UInt8(max(0, min(255, v))) } }
        return image(i.p, w, h) ?? g
    }
    static func encre(_ d: [UInt8], _ W: Int, _ x: Int, _ y: Int, _ w: Int, _ h: Int) -> Double {
        var n = 0; for j in y..<(y + h) { for i in x..<(x + w) where d[j * W + i] < 165 { n += 1 } }; return Double(n) / Double(w * h)
    }
}

/// Recherche des lignes tracées d'un tableau, même en perspective ou pliées.
enum Lignes {
    /// `lignes` : hauteur de chaque trait horizontal pour chaque x ; `traits` : abscisse de chaque trait vertical sur chaque ligne.
    struct Grille { var lignes: [[Double]]; var traits: [[Double]]; var force: [Int]; var score: Double }

    private static func masque(_ g: Gris) -> [UInt8] {
        let w = g.w, h = g.h, f = max(1, max(w, h) / 600), pw = w / f, ph = h / f
        var q = [Int](repeating: 0, count: pw * ph)
        for y in 0..<ph { for x in 0..<pw { var s = 0; for j in 0..<f { for i in 0..<f { s += Int(g.p[(y * f + j) * w + x * f + i]) } }; q[y * pw + x] = s / (f * f) } }
        func passe(_ a: [Int], _ r: Int, _ maxi: Bool, _ hor: Bool) -> [Int] {
            var o = a; let L = hor ? pw : ph, N = hor ? ph : pw
            for n in 0..<N { for k in 0..<L { var v = 0, c = 0; for d in max(0, k - r)...min(L - 1, k + r) { let e = hor ? a[n * pw + d] : a[d * pw + n]; if maxi { v = max(v, e) } else { v += e; c += 1 } }; let z = maxi ? v : v / c; if hor { o[n * pw + k] = z } else { o[k * pw + n] = z } } }
            return o
        }
        q = passe(passe(q, 7, true, true), 7, true, false); for _ in 0..<2 { q = passe(passe(q, 7, false, true), 7, false, false) }
        var m = [UInt8](repeating: 0, count: w * h)
        for y in 0..<h { let fy = min(Double(ph - 1), max(0, (Double(y) + 0.5) / Double(f) - 0.5)), j = min(ph - 2, Int(fy)), b = fy - Double(j)
            for x in 0..<w { let fx = min(Double(pw - 1), max(0, (Double(x) + 0.5) / Double(f) - 0.5)), i = min(pw - 2, Int(fx)), a = fx - Double(i), n = j * pw + i
                let c = (Double(q[n]) * (1 - a) + Double(q[n + 1]) * a) * (1 - b) + (Double(q[n + pw]) * (1 - a) + Double(q[n + pw + 1]) * a) * b
                if 1 - Double(g.p[y * w + x]) / max(40, c) > 0.2 { m[y * w + x] = 1 } } }
        return m
    }
    /// Ne garde que les suites d'au moins `L` points alignés selon une des pentes.
    private static func suites(_ m: [UInt8], _ w: Int, _ h: Int, _ L: Int, _ pentes: [Double], horizontal: Bool) -> [UInt8] {
        var o = [UInt8](repeating: 0, count: w * h); let A = horizontal ? w : h, B = horizontal ? h : w
        for t in pentes { let dec = (0..<A).map { Int((Double($0) * t).rounded()) }, e = abs(dec.last ?? 0) + 1
            for b0 in (-e)..<(B + e) { var deb = -1
                for a in 0...A { var on = false
                    if a < A { let b = b0 + dec[a]; if b >= 0 && b < B { on = m[horizontal ? b * w + a : a * w + b] != 0 } }
                    if on { if deb < 0 { deb = a } } else if deb >= 0 { if a - deb >= L { for k in deb..<a { let b = b0 + dec[k]; o[horizontal ? b * w + k : k * w + b] = 1 } }; deb = -1 }
                } } }
        return o
    }
    private static func epaissir(_ m: [UInt8], _ w: Int, _ h: Int, vertical: Bool) -> [UInt8] {
        var o = m; let d = vertical ? w : 1
        for n in d..<(w * h - d) where m[n] != 0 { o[n - d] = 1; o[n + d] = 1 }; return o
    }
    private static func boucher(_ m: [UInt8], _ w: Int, _ h: Int, _ L: Int) -> [UInt8] {
        var o = m; for y in 0..<h { var der = -1; for x in 0..<w where m[y * w + x] != 0 { if der >= 0 && x - der > 1 && x - der <= L { for k in der..<x { o[y * w + k] = 1 } }; der = x } }; return o
    }
    private static func composantes(_ m: [UInt8], _ w: Int, _ h: Int, y0: Int = 0, y1: Int? = nil) -> [[Int]] {
        var vu = m, L: [[Int]] = [], pile: [Int] = []
        for d in (y0 * w)..<((y1 ?? h) * w) where vu[d] != 0 { vu[d] = 0; pile = [d]; var c: [Int] = []
            while let n = pile.popLast() { c.append(n); let x = n % w, y = n / w
                for j in max(0, y - 1)...min(h - 1, y + 1) { for i in max(0, x - 1)...min(w - 1, x + 1) { let q = j * w + i; if vu[q] != 0 { vu[q] = 0; pile.append(q) } } } }
            L.append(c) }
        return L
    }
    private static func droite(_ x: [Double], _ y: [Double]) -> (Double, Double) {
        let n = Double(x.count), mx = x.reduce(0, +) / n, my = y.reduce(0, +) / n; var a = 0.0, b = 0.0
        for i in x.indices { a += (x[i] - mx) * (y[i] - my); b += (x[i] - mx) * (x[i] - mx) }; let t = b > 1e-9 ? a / b : 0; return (my - t * mx, t)
    }
    private static func mediane(_ a: [Double]) -> Double { a.isEmpty ? 0 : a.sorted()[a.count / 2] }

    private static func courbes(_ H: [UInt8], _ w: Int, _ h: Int) -> [[Double]] {
        var C: [[Double]] = []
        for c in composantes(H, w, h) { var s = [Double](repeating: 0, count: w), n = [Double](repeating: 0, count: w); for q in c { s[q % w] += Double(q / w); n[q % w] += 1 }
            let k = n.filter { $0 > 0 }; if k.count < 60 || mediane(k) > 14 { continue }
            C.append((0..<w).map { n[$0] > 0 ? s[$0] / n[$0] : .nan }) }
        func pos(_ v: [Double]) -> [Int] { v.indices.filter { !v[$0].isNaN } }
        var L = C.map { ($0, pos($0)) }.sorted { $0.1.count > $1.1.count }, out: [[Double]] = []
        while !L.isEmpty { var (a, ia) = L.removeFirst(); var encore = true
            while encore { encore = false
                for (k, e) in L.enumerated() { let (b, ib) = e; var g = 0, p: ArraySlice<Int>, q: ArraySlice<Int>
                    if ib[0] > ia.last! - 10 { g = ib[0] - ia.last!; p = ia.suffix(80); q = ib.prefix(20) } else if ia[0] > ib.last! - 10 { g = ia[0] - ib.last!; p = ia.prefix(80); q = ib.suffix(20) } else { continue }
                    if g > 260 { continue }
                    let f = droite(p.map(Double.init), p.map { a[$0] }), tx = q.map(Double.init).reduce(0, +) / Double(q.count), ty = q.map { b[$0] }.reduce(0, +) / Double(q.count)
                    if abs(f.0 + f.1 * tx - ty) < 5 + 0.03 * Double(max(0, g)) { for i in ib where a[i].isNaN { a[i] = b[i] }; ia = pos(a); L.remove(at: k); encore = true; break }
                } }
            out.append(a) }
        return out
    }
    private static func prolonger(_ v: [Double]) -> [Double] {
        let i = v.indices.filter { !v[$0].isNaN }; var r = v; var k = 0
        for x in i[0]...i.last! where v[x].isNaN { while i[k + 1] < x { k += 1 }; let a = i[k], b = i[k + 1]; r[x] = v[a] + (v[b] - v[a]) * Double(x - a) / Double(b - a) }
        let g = droite(i.prefix(120).map(Double.init), i.prefix(120).map { v[$0] }), d = droite(i.suffix(120).map(Double.init), i.suffix(120).map { v[$0] })
        for x in 0..<i[0] { r[x] = g.0 + g.1 * Double(x) }; for x in (i.last! + 1)..<max(v.count, i.last! + 1) { r[x] = d.0 + d.1 * Double(x) }
        return r
    }
    /// Ajustement d'un trait vertical (droite ou légère courbe) sur toutes les lignes.
    private static func ajuster(_ y: [Double], _ x: [Double], _ n: Int) -> [Double] {
        let f = droite(y, x); let r = zip(y, x).map { $1 - f.0 - f.1 * $0 }
        guard y.count >= 10 else { return (0..<n).map { f.0 + f.1 * Double($0) } }
        // terme du second degré sur le résidu, base centrée
        let m = y.reduce(0, +) / Double(y.count), v = y.map { ($0 - m) * ($0 - m) }, mv = v.reduce(0, +) / Double(v.count); var a = 0.0, b = 0.0
        for i in y.indices { a += (v[i] - mv) * r[i]; b += (v[i] - mv) * (v[i] - mv) }; let t = b > 1e-9 ? a / b : 0
        return (0..<n).map { let z = Double($0); return f.0 + f.1 * z + t * ((z - m) * (z - m) - mv) }
    }

    static func trouver(_ g: Gris) -> [Grille] {
        let w = g.w, h = g.h, m = masque(g)
        func tan(_ d: Double) -> Double { Foundation.tan(d * .pi / 180) }
        var H = suites(epaissir(m, w, h, vertical: true), w, h, 41, stride(from: -15.0, through: 15, by: 3).map(tan), horizontal: true)
        H = suites(boucher(H, w, h, 13), w, h, 65, stride(from: -15.0, through: 15, by: 2.5).map(tan), horizontal: true)
        let V = suites(epaissir(m, w, h, vertical: false), w, h, 25, stride(from: -20.0, through: 20, by: 4).map(tan), horizontal: false)
        let C = courbes(H, w, h).filter { v in Double(v.filter { !$0.isNaN }.count) > 0.3 * Double(w) }; guard C.count >= 7 else { return [] }
        var L = C.map { (n: $0.filter { !$0.isNaN }.count, v: prolonger($0)) }.sorted { mediane($0.v) < mediane($1.v) }
        var R = [L[0]]; for c in L.dropFirst() { if mediane(zip(c.v, R.last!.v).map { $0 - $1 }) < 9 { if c.n > R.last!.n { R[R.count - 1] = c } } else { R.append(c) } }; L = R
        guard L.count >= 7 else { return [] }
        var memo: [Int: [(Double, Double)]] = [:]
        func bande(_ s: Int) -> [(Double, Double)] {
            if let r = memo[s] { return r }; let a = L[s].v, b = L[s + 1].v; var M = [UInt8](repeating: 0, count: w * h)
            let y0 = max(0, Int(a.min()!)), y1 = min(h, Int(b.max()!) + 1); guard y1 > y0 else { return [] }
            for x in 0..<w { let u = max(0, Int(a[x]) + 3), v = min(h, Int(b[x]) - 2); if v > u { for y in u..<v where V[y * w + x] != 0 { M[y * w + x] = 1 } } }
            var o: [(Double, Double)] = []
            for c in composantes(M, w, h, y0: y0, y1: y1) { let ys = c.map { $0 / w }, xs = c.map { $0 % w }, ya = ys.min()!, yb = ys.max()!, xa = xs.min()!, xb = xs.max()!, xc = (xa + xb) / 2, B = b[xc] - a[xc]
                if Double(yb - ya + 1) < 0.8 * (B - 5) || Double(xb - xa) > 0.6 * B { continue }
                let f = droite(ys.map(Double.init), xs.map(Double.init)); var e = 0.0; for i in c.indices { e += abs(f.0 + f.1 * Double(ys[i]) - Double(xs[i])) }; if e / Double(c.count) > 4 { continue }
                o.append((f.0 + f.1 * a[xc], f.0 + f.1 * b[xc])) }
            memo[s] = o.sorted { $0.0 < $1.0 }; return memo[s]!
        }
        var sortie: [Grille] = []
        for s in 0...(L.count - 7) { for nl in [8, 7] where s + nl <= L.count {
            let l = Array(L[s..<(s + nl)]), dd = (0..<(nl - 1)).map { i in mediane(zip(l[i + 1].v, l[i].v).map { $0 - $1 }) }, d6 = Array(dd.suffix(6)), moy = d6.reduce(0, +) / 6
            let ec = (d6.map { ($0 - moy) * ($0 - moy) }.reduce(0, +) / 6).squareRoot() / moy; if d6.min()! < 25 || ec > 0.16 { continue }
            if nl == 8 && !(dd[0] / moy > 0.3 && dd[0] / moy < 1.6) { continue }
            var ch: [[(b: Int, t: Double, u: Double)]] = []
            for b in 0..<(nl - 1) { for (t, u) in bande(s + b) {
                if let k = ch.firstIndex(where: { q in let z = q.last!; return z.b < b && abs(z.u + (z.u - z.t) * Double(b - z.b - 1) - t) < 9 + 4 * Double(b - z.b - 1) }) { ch[k].append((b, t, u)) } else { ch.append([(b, t, u)]) } } }
            var cols = ch.filter { $0.count >= 3 }.map { q in (x: ajuster(q.flatMap { [Double($0.b), Double($0.b + 1)] }, q.flatMap { [$0.t, $0.u] }, nl), n: q.count) }
            func mx(_ v: [Double]) -> Double { v.reduce(0, +) / Double(v.count) }
            guard cols.count >= 7 else { continue }; cols.sort { mx($0.x) < mx($1.x) }
            let ec2 = zip(cols.dropFirst(), cols).map { mx($0.x) - mx($1.x) }.filter { $0 > 25 }, med = mediane(ec2); var F = [cols[0]]
            for c in cols.dropFirst() { if mx(c.x) - mx(F.last!.x) < 0.3 * med { F[F.count - 1] = (zip(c.x, F.last!.x).map { ($0 + $1) / 2 }, max(c.n, F.last!.n)) } else { F.append(c) } }
            let sc = F.map { Double(min($0.n, nl - 1)) }.reduce(0, +) / Double(nl - 1) + (nl == 8 ? 0.6 : 0) - 3 * ec - 0.5 * abs(Double(F.count) - 9.5)
            sortie.append(Grille(lignes: l.map(\\.v), traits: F.map(\\.x), force: F.map(\\.n), score: sc))
        } }
        return Array(sortie.sorted { $0.score > $1.score }.prefix(8))
    }
}
'''
open(p,'w',encoding='utf8').write(s); print('lignes ok')

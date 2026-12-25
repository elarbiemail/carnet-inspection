p='Services/ScanTS.swift'; s=open(p,encoding='utf8').read()
def r(a,b):
    global s
    assert s.count(a)==1,(s.count(a),a[:80]); s=s.replace(a,b,1)
r("        guard let q = choix, let plein","        guard var q = choix, let plein")
r("        // mise à plat : colonne des jours + 8 heures, bande au-dessus + en-tête + 6 jours\n        let cw = 200, ch = 92, lj = 170, W = lj + 8 * cw, H = ch * 8, x0 = q.rtl ? 0 : lj\n        var out","        let cw = 200, ch = 92, lj = 170, W = lj + 8 * cw, H = ch * 8\n        var out")
i=s.index("        for y in 0..<H { let j = Double(y) / Double(ch) - 2\n"); j=s.index("        guard let plat0 = Gris.image(out, W, H)")
s=s[:i]+'''        // planche des cases, séparées et sans leurs traits : heures de l'en-tête puis séances
        let mx = 70, my = 44, PW = 8 * (cw + mx) + mx, PH = 7 * (ch + my) + my
        var planche = [UInt8](repeating: 255, count: PW * PH), pleines = Set<Int>()
        for z in 0..<7 { for col in 0..<8 { var encre = 0
            for v in 0..<ch { let j = Double(z) - 1 + 0.07 + 0.86 * Double(v) / Double(ch), xa = trait(o + col, j), xb = trait(o + col + 1, j)
                for u in 0..<cw { let x = xa + (xb - xa) * (0.045 + 0.91 * Double(u) / Double(cw)), a = plein.lire(x * k, ligne(j, x) * k)
                    planche[(my + z * (ch + my) + v) * PW + mx + col * (cw + mx) + u] = a; if a < 165 && v > 8 && v < ch - 8 && u > 8 && u < cw - 8 { encre += 1 } } }
            if Double(encre) > 0.006 * Double(cw * ch) { pleines.insert(z * 8 + col) } else { for v in 0..<ch { for u in 0..<cw { planche[(my + z * (ch + my) + v) * PW + mx + col * (cw + mx) + u] = 255 } } }
        } }
        let U = CGRect(x: 0, y: 0, width: 1, height: 1); var lus: [(z: Int, col: Int, m: [String: Any])] = []
        if let pl = Gris.image(planche, PW, PH) { for i in [pl, Gris.renforcer(pl)] { for m in passe(i, ["en-US", "fr-FR"], U) {
            let x = ((m["x"] as? Double ?? 0) + (m["w"] as? Double ?? 0) / 2) * Double(PW), y = ((m["y"] as? Double ?? 0) + (m["h"] as? Double ?? 0) / 2) * Double(PH), lar = (m["w"] as? Double ?? 0) * Double(PW)
            let col = Int((x - Double(mx) / 2) / Double(cw + mx)), z = Int((y - Double(my) / 2) / Double(ch + my)); if lar < Double(cw + mx), col >= 0, col < 8, z >= 0, z < 7 { lus.append((z, col, m)) } } } }
        // heures de l'en-tête : le découpage de la journée qui en explique le plus
        let ent = lus.filter { $0.z == 0 }, hs = call(["op": "plages", "textes": ent.map { ($0.m["t"] as? [String])?.first ?? "" }])["plages"] as? [Int] ?? []
        var vu: [Int: Int] = [:]; for (n, e) in ent.enumerated() where n < hs.count && hs[n] >= 0 { vu[e.col] = hs[n] }
        var mieux = 0
        for M in modeles { for rtl in [true, false] { let h8 = rtl ? Array(M.reversed()) : M, ok = vu.filter { h8[$0.key] == $0.value }.count; if ok > mieux && ok >= 2 { mieux = ok; q.heures = h8; q.rtl = rtl; q.lues = ok } } }
        // mise à plat : colonne des jours + 8 heures, bande au-dessus + en-tête + 6 jours
        let x0 = q.rtl ? 0 : lj
'''+s[i:]
s=s[:j+len(s)-0] if False else s
i=s.index("        // chaque case lue seule : un petit chiffre isolé"); j=s.index("        func fixe(_ t: String")
s=s[:i]+'''        // cases lues seules sur la planche : replacées à leur endroit
        for e in lus where e.z > 0 && pleines.contains(e.z * 8 + e.col) { var v = e.m
            let w = min((v["w"] as? Double ?? 0) * Double(PW), Double(cw) * 0.8), cx = Double(x0 + e.col * cw) + Double(cw) / 2
            v["x"] = (cx - w / 2) / Double(W); v["w"] = w / Double(W); v["y"] = T + (Double(e.z + 1) + 0.3) / 8 * E; v["h"] = 0.4 / 8 * E; mots.append(v) }
'''+s[j:]
r('for i in [plat, cor] { ajouter((passe(i, ["en-US", "fr-FR"], u) + passe(i, ["ar-SA"], u)).filter { m in','for (i, lg) in [(plat, ["en-US", "fr-FR"]), (cor, ["en-US", "fr-FR"]), (plat, ["ar-SA"])] { ajouter(passe(i, lg, u).filter { m in')
i=s.index("    static func encre(_ d: [UInt8]"); j=s.index("\n",s.index("return Double(n) / Double(w * h)",i)); j=s.index("    }\n",i)+6 if s[i:i+400].count("\n")>3 else j+1
s=s[:i]+s[i:]
open(p,'w',encoding='utf8').write(s); print('lignes2 ok')

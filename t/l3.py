p='Services/ScanTS.swift'; s=open(p,encoding='utf8').read()
a='''        for m in motsPage { if let y = m["y"] as? Double, let h = m["h"] as? Double, y + h < haut {'''
assert s.count(a)==1
s=s.replace(a,'''        // « 8:00 … 14:00 12:00 … 18:00 » ajoutés à la main juste au-dessus de l'en-tête
        for m in motsPage { if let y = m["y"] as? Double, let h = m["h"] as? Double, let x = m["x"] as? Double, let lar = m["w"] as? Double, let t = (m["t"] as? [String])?.first,
            t.range(of: #"^[\\d\\s:.,;/oO°]{3,13}$"#, options: .regularExpression) != nil {
            let px = (x + lar / 2) * Double(im.w), dj = ligne(1, px) - ligne(0, px), z = ((y + h / 2) * Double(im.h) - ligne(0, px)) / dj, e = c.lignes.count > 7 ? (c.lignes[1][min(max(Int(px), 0), im.w - 1)] - c.lignes[0][min(max(Int(px), 0), im.w - 1)]) / dj : 1
            if z < -e && z > -e - 0.9 { var v = m; v["x"] = 0.45; v["y"] = T + 0.55 / 8 * E - 0.007; v["h"] = 0.014; v["w"] = 0.05; mots.append(v) }
        } }
'''+a)
open(p,'w',encoding='utf8').write(s); print('l3 ok')

def F(p): return open(p,encoding='utf8').read()
def W(p,s): open(p,'w',encoding='utf8').write(s)
def r(s,a,b):
    assert s.count(a)>=1,a[:90]; return s.replace(a,b,1)
p='Services/ScanTS.swift'; s=F(p)
s=r(s,"var textes: [String] = []; var lectures = 1 }","var textes: [String] = []; var lectures = 1; var double = false }")
i=s.index("    /// Tant que la feuille ne bouge pas, chaque"); j=s.index("        let (p, geo) = redresser(g, nil), l = lire(p, cycle: cycle)\n")
s=s[:i]+'''    /// Une feuille immobile n'est lue qu'une fois (deux si le tableau n'a pas été trouvé) ; dès qu'elle bouge, on recommence.
    static func direct(_ g: CGImage, avant: Direct?, cycle: String) -> Direct {
        if var a = avant, ecart(g, a.brut) < 0.03 {
            guard !a.lecture.grille, a.lectures < 3 else { return a }
            let (p, geo) = redresser(g, nil), l = lire(p, cycle: cycle)
            a.lectures += 1; if l.grille { a.lecture = l; a.page = p; a.geo = geo; a.cases = placer(l, geo) }
            return a
        }
'''+s[j:]
W(p,s)
p='Views/Teachers/ScanServiceView.swift'; s=F(p)
s=r(s,"if l.grille, studio, let x = l.extrait {","if l.grille, studio, !l.double, let x = l.extrait {")
s=r(s,'''        return v.lectures < 4 ? "Tableau lu. Ne bougez pas : la lecture se précise (\\(v.lectures) sur 4)." : "Lecture stabilisée : vous pouvez la garder."
''','''        if seconde { return "Tableau lu. Seconde lecture en cours, ne bougez pas la feuille…" }
        return v.lecture.double ? "Tableau lu deux fois : vous pouvez garder la page." : "Tableau lu : vous pouvez garder la page."
''')
s=r(s,'(vue!.lectures >= 4 ? "checkmark.circle.fill"','(!seconde ? "checkmark.circle.fill"')
s=r(s,"    @State private var gardee = false\n","    @State private var gardee = false\n    @State private var seconde = false\n    @State private var studio: Bool? = nil\n")
s=r(s,"lecture = avant == nil || avant!.lectures < 4","lecture = avant == nil || !avant!.lecture.grille")
i=s.index("            if avant == nil || d.bouge || d.lectures != avant!.lectures {"); j=s.index("        }\n    }\n}\n",i)
s=s[:i]+'''            var n = d; n.bouge = false
            if avant == nil || d.bouge || d.lectures != avant!.lectures {
                vue = n; montrer(n.lecture)
                if m.ctx.ensId.isEmpty { qui = await m.proprietaire(n.lecture) }
            }
            // seconde lecture par LeStudio IA (sur ce Mac) : l'accord des deux moteurs confirme les cases
            if n.lecture.grille, !n.lecture.double, let x = n.lecture.extrait {
                if studio == nil { studio = await ScanTS.studioDisponible() }
                if studio == true {
                    seconde = true
                    if let t = await ScanTS.tableau(x) {
                        let l0 = n.lecture, cyc2 = m.cycle(m.ctx.ensId.or(qui))
                        n.lecture = await Task.detached { var y = l0; ScanTS.relire(&y, tableau: t, cycle: cyc2); return y }.value
                    }
                    seconde = false
                }
                n.lecture.double = studio == true
                if Task.isCancelled { return }
                montrer(n.lecture)
            }
            vue = n
            try? await Task.sleep(for: .milliseconds(n.lecture.grille ? 700 : 150))
'''+s[j:]
s=r(s,"    private func boucle() async {","""    private func montrer(_ l: ScanTS.Lecture) {
        var x = ScanDossier(page: nil, pages: [], ensId: "", ensSur: false, lignes: [], alertes: []); m.remplir(&x, l.fiche); lignes = x.lignes
    }
    private func boucle() async {""")
W(p,s); print("direct2 ok")

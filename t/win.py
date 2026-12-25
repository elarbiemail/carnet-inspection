import re
p='Views/ScanServiceWindow.cs'; s=open(p,encoding='utf-8-sig').read()
def r(a,b):
    global s
    assert s.count(a)==1,(s.count(a),a[:80]); s=s.replace(a,b,1)
r("private int _sel = -1; private bool _maj;","private int _sel = -1; private bool _maj; private JsonObject _edit; private bool _tout;")
r("            foreach (var l in d.Lignes.ToList())\n            {\n                var g = new Grid","            if (_edit != null && !d.Lignes.Contains(_edit)) _edit = null;\n            _form.Children.Add(Grille(d));\n            if (_edit == null && !_tout) Texte(\"Cliquez sur une séance pour la corriger, sur une case vide pour en ajouter une.\", Brushes.Gray);\n            foreach (var l in d.Lignes.Where(l => _tout || l == _edit).ToList())\n            {\n                var g = new Grid")
r("            var bas = new WrapPanel();","            if (_edit != null && !_tout) _form.Children.Add(Bouton(\"Valider cette séance\", () => { if (S(_edit, \"classe\").Length > 0) _edit[\"sur\"] = true; _edit = null; Afficher(); }));\n            var bas = new WrapPanel();")
r("            B(Bouton(\"+ Ajouter une séance\"","            B(Bouton(_tout ? \"Masquer la liste\" : \"Liste détaillée\", () => { _tout = !_tout; Afficher(); }));\n            B(Bouton(\"+ Ajouter une séance\"")
r('["classe"] = "", ["salle"] = "", ["sur"] = true }); Afficher(); }));','["classe"] = "", ["salle"] = "", ["sur"] = true }); _edit = d.Lignes[^1]; Afficher(); }));')
r("        private void Texte(string t, IBrush c, bool gras = false)",'''        /// <summary>Emploi du temps graphique : vert, lecture sûre ; orange, à vérifier ; rouge, deux séances au même moment.</summary>
        private Control Grille(Dossier d)
        {
            const double g = 78, h = 42, t = 22; var c = new Canvas { Height = t + 6 * h, MinWidth = 620, ClipToBounds = true };
            var m = ScanTS.Call(new JsonObject { ["op"] = "modele", ["horaire"] = new JsonArray(d.Lignes.Select(l => l.DeepClone()).ToArray()) });
            var jours = ((JsonArray)m["jours"]).Select(x => x.ToString()).ToList(); var places = new List<(Control C, double X, double W, double M)>();
            void Poser(Control x, double y, double haut) { Canvas.SetTop(x, y); if (haut > 0) x.Height = haut; c.Children.Add(x); }
            for (int j = 0; j < jours.Count; j++) Poser(new TextBlock { Text = jours[j], FontSize = 12, FontWeight = FontWeight.SemiBold }, t + j * h + 13, 0);
            var trait = new SolidColorBrush(Color.FromArgb(60, 128, 128, 128));
            foreach (var x in ((JsonArray)m["heures"]).OfType<JsonObject>())
            {
                double px = (double)x["x"], pw = (double)x["w"]; string a = S(x, "h"), b = S(x, "fin"); var e = new TextBlock { Text = a, FontSize = 11, Opacity = 0.65 }; Poser(e, 2, 0); places.Add((e, px, 0, 0));
                for (int j = 0; j < jours.Count; j++) { var jour = jours[j]; var v = new Border { Background = Brushes.Transparent, BorderBrush = trait, BorderThickness = new Thickness(0.5), Cursor = new Cursor(StandardCursorType.Hand) }; v.PointerPressed += (_, _) => { _edit = new JsonObject { ["jour"] = jour, ["debut"] = a, ["fin"] = b, ["classe"] = "", ["salle"] = "", ["sur"] = true }; d.Lignes.Add(_edit); Dispatcher.UIThread.Post(Afficher); }; Poser(v, t + j * h, h); places.Add((v, px, pw, 0)); }
            }
            foreach (var x in ((JsonArray)m["blocs"]).OfType<JsonObject>())
            {
                var l = d.Lignes[(int)x["i"]]; bool ok = (bool?)l["sur"] != false && S(l, "classe").Length > 0, conflit = (bool)x["conflit"]; var k = conflit ? Color.FromRgb(192, 57, 43) : ok ? Color.FromRgb(46, 158, 91) : Color.FromRgb(214, 137, 16);
                var n = new TextBlock { Text = (S(l, "classe").Length > 0 ? S(l, "classe") : "?") + (S(l, "salle").Length > 0 ? " · " + S(l, "salle") : ""), FontSize = 11.5, FontWeight = FontWeight.SemiBold, TextTrimming = TextTrimming.CharacterEllipsis, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
                var v = new Border { Child = n, CornerRadius = new CornerRadius(7), Padding = new Thickness(3, 0), Background = new SolidColorBrush(Color.FromArgb(45, k.R, k.G, k.B)), BorderBrush = new SolidColorBrush(k), BorderThickness = new Thickness(l == _edit ? 2.5 : 1.3), Cursor = new Cursor(StandardCursorType.Hand) };
                ToolTip.SetTip(v, conflit ? "Deux séances au même moment" : ok ? "Lecture sûre" : "À vérifier"); v.PointerPressed += (_, _) => { _edit = l == _edit ? null : l; Dispatcher.UIThread.Post(Afficher); };
                Poser(v, t + (int)x["j"] * h + 2, h - 4); places.Add((v, (double)x["x"], (double)x["w"], 3));
            }
            void Largeur() { double L = Math.Max(100, c.Bounds.Width - g); foreach (var (q, x, w, z) in places) { Canvas.SetLeft(q, g + x * L + z / 2); if (w > 0) q.Width = Math.Max(4, w * L - z); } }
            c.SizeChanged += (_, _) => Largeur(); return c;
        }
        private void Texte(string t, IBrush c, bool gras = false)''')
open(p,'w',encoding='utf-8').write(s)
for p in ('InspectionApp.csproj','installer/iNSPECTAPP.iss'):
    s=open(p,encoding='utf-8').read(); open(p,'w',encoding='utf-8').write(s.replace('1.7.0','1.8.0'))
print('win ok')

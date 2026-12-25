using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using InspectionApp.Models;
using InspectionApp.Services;
using InspectionApp.Services.Carnet;
using Microsoft.Extensions.DependencyInjection;
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Text.Encodings.Web;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Threading;
using System.Threading.Tasks;

namespace InspectionApp.Views
{
    /// <summary>
    /// « Scanner un tableau de service » : photo, scan ou PDF → lecture → relecture par l'inspecteur → emploi du temps.
    /// Ouvert depuis la validation des tableaux, la fiche enseignant ou la fiche établissement.
    /// </summary>
    public sealed class ScanServiceWindow : Window
    {
        private sealed class Dossier { public ScanTS.Page Page; public Teacher Ens; public bool Sur; public List<JsonObject> Lignes = new(); public List<string> Alertes = new(); public bool Recoupe, Ok; public JsonObject Fiche; }

        private readonly List<Teacher> _ens; private readonly Teacher _seul; private readonly string _cycle;
        private readonly Func<Teacher, List<TimetableSlot>, Task<string>> _enregistrer;
        private readonly List<ScanTS.Page> _pages = new(); private readonly List<Dossier> _dossiers = new();
        private readonly TextBlock _etat = new() { TextWrapping = TextWrapping.Wrap, VerticalAlignment = VerticalAlignment.Center };
        private readonly ProgressBar _barre = new() { IsIndeterminate = true, IsVisible = false, Height = 4 };
        private readonly ListBox _liste = new() { MinWidth = 210 }; private readonly Image _image = new() { Stretch = Stretch.Uniform };
        private readonly StackPanel _form = new() { Spacing = 8, Margin = new Thickness(14) }; private readonly StackPanel _actions = new() { Orientation = Orientation.Horizontal, Spacing = 10 };
        private readonly Button _arreter = new() { Content = "Arrêter", IsVisible = false }; private CancellationTokenSource _cts; private int _sel = -1; private bool _maj;

        public ScanServiceWindow() : this(new List<Teacher>(), null, "", null) { }
        /// <param name="enregistrer">Enregistre les créneaux et renvoie le résultat du contrôle à afficher.</param>
        public ScanServiceWindow(IEnumerable<Teacher> ens, Teacher seul, string cycle, Func<Teacher, List<TimetableSlot>, Task<string>> enregistrer)
        {
            _ens = ens.OrderBy(t => t.FullName).ToList(); _seul = seul; _cycle = cycle ?? ""; _enregistrer = enregistrer;
            Title = "Scanner un tableau de service"; Width = 1180; Height = 760; MinWidth = 900; MinHeight = 560; WindowStartupLocation = WindowStartupLocation.CenterOwner;
            var ouvrir = Bouton("Images ou PDF…", async () => await OuvrirAsync(), true); var json = Bouton("Importer un JSON…", async () => await ImporterAsync());
            _arreter.Click += (_, _) => _cts?.Cancel(); _actions.Children.Add(ouvrir); _actions.Children.Add(json); _actions.Children.Add(_arreter);
            var haut = new StackPanel { Margin = new Thickness(14, 12), Spacing = 8, Children = { _actions, _etat, _barre } };
            _etat.Text = "Choisissez les feuilles personnelles (plusieurs feuilles, recto et verso, à l'endroit ou non), ou déposez-les ici. Rien n'est enregistré avant votre relecture.";
            _liste.SelectionChanged += (_, _) => { if (!_maj && _liste.SelectedIndex >= 0) { _sel = _liste.SelectedIndex; Afficher(); } };
            var g = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*") }; Grid.SetColumn(_liste, 0);
            var dr = new Grid { RowDefinitions = new RowDefinitions("5*,6,6*") }; Grid.SetColumn(dr, 1);
            var vue = new Border { Child = _image, Background = Brushes.White, Padding = new Thickness(6) }; Grid.SetRow(vue, 0);
            var sp = new GridSplitter { ResizeDirection = GridResizeDirection.Rows }; Grid.SetRow(sp, 1); var f = new ScrollViewer { Content = _form }; Grid.SetRow(f, 2);
            dr.Children.Add(vue); dr.Children.Add(sp); dr.Children.Add(f); g.Children.Add(_liste); g.Children.Add(dr); _liste.IsVisible = false;
            var d = new DockPanel(); DockPanel.SetDock(haut, Dock.Top); d.Children.Add(haut); d.Children.Add(g); Content = d;
            DragDrop.SetAllowDrop(this, true); AddHandler(DragDrop.DropEvent, async (_, e) => { var l = e.Data.GetFiles()?.Select(x => x.TryGetLocalPath()).Where(x => x != null).ToList(); if (l?.Count > 0) await LireAsync(l); });
            KeyDown += (_, e) => { if (e.Key == Key.Escape) Close(); }; Closing += (_, _) => _cts?.Cancel();
        }
        private static Button Bouton(string t, Func<Task> f, bool primaire = false) { var b = new Button { Content = t }; b.Classes.Add(primaire ? "Primary" : "Ghost"); b.Click += async (_, _) => await f(); return b; }
        private static Button Bouton(string t, Action f, bool primaire = false) => Bouton(t, () => { f(); return Task.CompletedTask; }, primaire);
        private static string S(JsonObject o, string k) => o?[k]?.ToString() ?? "";

        private async Task OuvrirAsync()
        {
            var l = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions { Title = "Feuilles personnelles", AllowMultiple = true, FileTypeFilter = new[] { new FilePickerFileType("Images et PDF") { Patterns = new[] { "*.pdf", "*.jpg", "*.jpeg", "*.png", "*.webp", "*.bmp" } } } });
            var p = l.Select(x => x.TryGetLocalPath()).Where(x => x != null).ToList(); if (p.Count > 0) await LireAsync(p);
        }
        public async Task LireAsync(List<string> fichiers)
        {
            if (_barre.IsVisible) return; _cts = new CancellationTokenSource(); var ct = _cts.Token; Occupe(true); string fin = "";
            try
            {
                var debut = _pages.Count; foreach (var f in fichiers) { _etat.Text = "Ouverture de " + Path.GetFileName(f) + "…"; try { _pages.AddRange(await ScanTS.OuvrirAsync(f)); } catch (Exception ex) { fin += Path.GetFileName(f) + " : " + ex.Message + " "; } }
                var ens = ScanTS.Ens(_ens); var studio = await ScanTS.StudioAsync(); var infos = new List<(bool G, string Id, bool Sur)>(); var neuves = _pages.Skip(debut).ToList();
                for (int i = 0; i < neuves.Count; i++)
                {
                    var p = neuves[i]; _etat.Text = $"Page {i + 1} sur {neuves.Count} : redressement et lecture…"; await Task.Run(() => ScanTS.Lire(p, _cycle, ct), ct);
                    if (p.Grille && studio && p.Extrait != null) { _etat.Text = $"Page {i + 1} sur {neuves.Count} : lecture de la grille…"; await LireGrilleAsync(p, ct); }
                    var q = await Task.Run(() => ScanTS.Qui(p, ens)); infos.Add((p.Grille, q.Id, q.Sur));
                }
                var a = new JsonArray(neuves.Select((p, i) => (JsonNode)new JsonObject { ["grille"] = infos[i].G, ["id"] = infos[i].Id, ["sur"] = infos[i].Sur, ["source"] = p.Source }).ToArray());
                foreach (var d in (ScanTS.Call(new JsonObject { ["op"] = "assembler", ["pages"] = a })["dossiers"] as JsonArray).OfType<JsonObject>())
                {
                    var p = neuves[(int)d["page"]]; var lu = _ens.FirstOrDefault(t => t.Id.ToString() == S(d, "id")); var x = new Dossier { Page = p, Ens = _seul ?? lu, Sur = _seul != null || (bool)d["sur"] }; Remplir(x, p.Fiche);
                    if (_seul != null && lu != null && lu.Id != _seul.Id && (bool)d["sur"]) x.Alertes.Insert(0, $"Cette feuille semble être celle de {lu.FullName}.");
                    if (x.Lignes.Count == 0 && ScanTS.GeminiPret) { _etat.Text = "Lecture par Gemini…"; try { Remplir(x, await ScanTS.GeminiAsync(p, _cycle, ct)); } catch (OperationCanceledException) { throw; } catch (Exception ex) { x.Alertes.Add(ex.Message); } }
                    if (x.Lignes.Count == 0) x.Alertes.Add(studio || ScanTS.GeminiPret ? "Emploi du temps non lu sur cette page : saisissez les séances en regardant l'image." : "Pour lire l'écriture, ouvrez LeStudio IA sur cette machine ou ajoutez une clé Gemini (Paramètres ▸ Assistant IA). Vous pouvez aussi saisir les séances en regardant l'image.");
                    _dossiers.Add(x);
                }
                fin += $"{_dossiers.Count} tableau(x) à relire."; if (_sel < 0 && _dossiers.Count > 0) _sel = 0;
            }
            catch (OperationCanceledException) { fin = "Lecture arrêtée."; }
            catch (Exception ex) { fin = "Lecture impossible : " + ex.Message; }
            Occupe(false); _etat.Text = fin; Liste(); Afficher();
        }
        /// <summary>Lecture de la grille par LeStudio IA ; si le sens de la page est incertain, l'autre sens est essayé.</summary>
        private async Task LireGrilleAsync(ScanTS.Page p, CancellationToken ct)
        {
            var t = await ScanTS.TableauAsync(p.Extrait, ct); if (t != null && await Task.Run(() => ScanTS.Tableau(p, t, _cycle))) return; if (p.Sens) return;
            var r = ScanTS.Tourner(p.Extrait, 180); t = await ScanTS.TableauAsync(r, ct); if (t != null && await Task.Run(() => ScanTS.Tableau(p, t, _cycle))) { p.Extrait = r; p.Jpeg = ScanTS.Tourner(p.Jpeg, 180); } else p.Grille = false;
        }
        private void Occupe(bool v) { _barre.IsVisible = v; _arreter.IsVisible = v; foreach (var b in _actions.Children.OfType<Button>().Where(b => b != _arreter)) b.IsEnabled = !v; _form.IsEnabled = !v; }
        private static void Remplir(Dossier d, JsonObject f)
        {
            d.Fiche = f; d.Lignes = (f?["horaire"] as JsonArray)?.OfType<JsonObject>().Select(x => { var l = x.DeepClone() as JsonObject; if (S(l, "classe") == "Classe ?") l["classe"] = ""; return l; }).ToList() ?? new();
            d.Alertes = (f?["alertes"] as JsonArray)?.Select(x => x.ToString()).ToList() ?? new(); d.Recoupe = (bool?)f?["recoupe"] ?? false;
        }
        private async Task ImporterAsync()
        {
            var l = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions { Title = "Fichier JSON", FileTypeFilter = new[] { new FilePickerFileType("JSON") { Patterns = new[] { "*.json" } } } }); var p = l.FirstOrDefault()?.TryGetLocalPath(); if (p == null) return;
            var fs = (ScanTS.Call(new JsonObject { ["op"] = "lire", ["texte"] = await File.ReadAllTextAsync(p, Encoding.UTF8), ["opts"] = new JsonObject { ["cycle"] = _cycle } })["fiches"] as JsonArray)?.OfType<JsonObject>().ToList() ?? new(); var ens = ScanTS.Ens(_ens);
            foreach (var f in fs)
            {
                if ((f["horaire"] as JsonArray)?.Count is null or 0) continue; var q = ScanTS.Call(new JsonObject { ["op"] = "rapprocher", ["fiche"] = f.DeepClone(), ["ens"] = ens.DeepClone(), ["ctx"] = new JsonObject() })["ens"] as JsonObject;
                var x = new Dossier { Ens = _seul ?? _ens.FirstOrDefault(t => t.Id.ToString() == S(q, "id")), Sur = _seul != null || ((bool?)q?["sur"] ?? false) }; Remplir(x, f.DeepClone() as JsonObject); _dossiers.Add(x);
            }
            _etat.Text = _dossiers.Count == 0 ? "Aucun emploi du temps dans ce fichier JSON." : $"{_dossiers.Count} tableau(x) à relire."; if (_sel < 0 && _dossiers.Count > 0) _sel = 0; Liste(); Afficher();
        }
        private void Liste()
        {
            _maj = true; _liste.IsVisible = _dossiers.Count > 1;
            _liste.ItemsSource = _dossiers.Select((d, i) => (d.Ok ? "✓ " : "") + (d.Ens?.FullName ?? $"Feuille {i + 1} — à attribuer")).ToList(); _liste.SelectedIndex = _sel; _maj = false;
        }
        private void Afficher()
        {
            _form.Children.Clear(); _image.Source = null; if (_sel < 0 || _sel >= _dossiers.Count) return; var d = _dossiers[_sel];
            if (d.Page != null) using (var ms = new MemoryStream(d.Page.Extrait ?? d.Page.Jpeg)) _image.Source = new Bitmap(ms);
            if (_seul == null) { var cb = new ComboBox { ItemsSource = _ens.Select(t => t.FullName + (ScanTS.Ppr(t).Length > 0 ? " · " + ScanTS.Ppr(t) : "")).ToList(), SelectedIndex = d.Ens == null ? -1 : _ens.IndexOf(d.Ens), PlaceholderText = "Enseignant(e) à choisir", MinWidth = 320 }; cb.SelectionChanged += (_, _) => { if (cb.SelectedIndex >= 0) { d.Ens = _ens[cb.SelectedIndex]; d.Sur = true; Dispatcher.UIThread.Post(() => { Liste(); Afficher(); }); } }; _form.Children.Add(cb); }
            else _form.Children.Add(new TextBlock { Text = _seul.FullName, FontWeight = FontWeight.Bold, FontSize = 15 });
            if (d.Ens != null && !d.Sur) Texte("Enseignant(e) à confirmer.", Brushes.DarkOrange);
            if (d.Recoupe) Texte("La grille correspond au récapitulatif de la fiche.", Brushes.SeaGreen); foreach (var a in d.Alertes) Texte("⚠ " + a, Brushes.DarkOrange);
            var noms = d.Lignes.Select(l => S(l, "classe")).Where(c => c.Length > 0).Distinct().OrderBy(c => c).ToList();
            if (noms.Count > 0)
            {
                Texte("Classes lues — une écriture corrigée ici change dans toutes ses séances", null, true); var w = new WrapPanel();
                foreach (var n in noms) { var tb = new TextBox { Text = n, Width = 130, Margin = new Thickness(0, 0, 4, 4) }; void Ok() { var v = tb.Text?.Trim() ?? ""; if (v.Length == 0 || v == n) return; foreach (var l in d.Lignes.Where(l => S(l, "classe") == n)) l["classe"] = v; Dispatcher.UIThread.Post(Afficher); } tb.LostFocus += (_, _) => Ok(); tb.KeyDown += (_, e) => { if (e.Key == Key.Enter) Ok(); }; w.Children.Add(tb); w.Children.Add(new TextBlock { Text = "× " + d.Lignes.Count(l => S(l, "classe") == n), VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 14, 0) }); }
                _form.Children.Add(w);
            }
            int av = d.Lignes.Count(l => (bool?)l["sur"] == false); var t = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 12, Children = { new TextBlock { Text = $"Séances ({d.Lignes.Count}) · " + (av == 0 ? "tout est vérifié" : $"{av} à vérifier"), FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center } } };
            if (av > 0) t.Children.Add(Bouton("J'ai tout vérifié", () => { foreach (var l in d.Lignes.Where(l => S(l, "classe").Length > 0)) l["sur"] = true; Afficher(); })); _form.Children.Add(t);
            var jours = new[] { "Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi" };
            foreach (var l in d.Lignes.ToList())
            {
                var g = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,120,70,70,*,Auto") }; var ck = new CheckBox { IsChecked = (bool?)l["sur"] != false, MinWidth = 0 }; ToolTip.SetTip(ck, "Séance vérifiée"); ck.IsCheckedChanged += (_, _) => l["sur"] = ck.IsChecked == true;
                var j = new ComboBox { ItemsSource = jours, SelectedItem = S(l, "jour"), HorizontalAlignment = HorizontalAlignment.Stretch }; j.SelectionChanged += (_, _) => l["jour"] = j.SelectedItem?.ToString();
                TextBox Z(string k) { var b = new TextBox { Text = S(l, k), Watermark = k == "classe" ? "Classe" : "08:00" }; b.TextChanged += (_, _) => l[k] = b.Text ?? ""; return b; }
                if ((bool?)l["sur"] == false) g.Background = new SolidColorBrush(Color.FromArgb(38, 255, 150, 0));
                var x = Bouton("✕", () => { d.Lignes.Remove(l); Afficher(); }); Control[] cs = { ck, j, Z("debut"), Z("fin"), Z("classe"), x }; for (int i = 0; i < cs.Length; i++) { cs[i].Margin = new Thickness(0, 0, 6, 0); Grid.SetColumn(cs[i], i); g.Children.Add(cs[i]); } _form.Children.Add(g);
            }
            var bas = new WrapPanel(); void B(Button b) { b.Margin = new Thickness(0, 0, 8, 8); bas.Children.Add(b); }
            B(Bouton("+ Ajouter une séance", () => { var z = d.Lignes.LastOrDefault(); d.Lignes.Add(new JsonObject { ["jour"] = z == null ? "Lundi" : S(z, "jour"), ["debut"] = z == null ? "08:00" : S(z, "fin"), ["fin"] = "", ["classe"] = "", ["salle"] = "", ["sur"] = true }); Afficher(); }));
            if (d.Page != null) B(Bouton("Tourner et relire", async () => { d.Page.Jpeg = ScanTS.Tourner(d.Page.Jpeg, 90); d.Page.Extrait = null; Occupe(true); _cts = new CancellationTokenSource(); try { d.Page.Grille = false; d.Page.Fiche = null; await Task.Run(() => ScanTS.Lire(d.Page, _cycle, _cts.Token)); if (d.Page.Extrait != null && await ScanTS.StudioAsync()) await LireGrilleAsync(d.Page, _cts.Token); if (d.Page.Fiche != null) Remplir(d, d.Page.Fiche); } catch (Exception ex) { _etat.Text = ex.Message; } Occupe(false); Afficher(); }));
            if (d.Page != null && ScanTS.GeminiPret) B(Bouton("Relire avec Gemini", async () => { Occupe(true); _cts = new CancellationTokenSource(); _etat.Text = "Relecture avec Gemini…"; try { Remplir(d, ScanTS.Fusion(await ScanTS.GeminiAsync(d.Page, _cycle, _cts.Token), (d.Fiche?["horaire"] as JsonArray)?.Count > 0 ? d.Fiche : null)); _etat.Text = "Les deux lectures ont été comparées."; } catch (Exception ex) { _etat.Text = ex.Message; } Occupe(false); Afficher(); }));
            B(Bouton("Copier le JSON", async () => { await Clipboard!.SetTextAsync(new JsonObject { ["nom"] = d.Ens?.FullName, ["ppr"] = d.Ens == null ? "" : ScanTS.Ppr(d.Ens), ["recap"] = d.Fiche?["recap"]?.DeepClone(), ["totalHeures"] = d.Fiche?["total"]?.DeepClone(), ["horaire"] = new JsonArray(d.Lignes.Select(l => l.DeepClone()).ToArray()) }.ToJsonString(new JsonSerializerOptions { WriteIndented = true, Encoder = JavaScriptEncoder.UnsafeRelaxedJsonEscaping })); _etat.Text = "JSON copié."; }));
            var sv = Bouton(d.Ok ? "Enregistrer de nouveau" : (d.Ens?.EmploiDuTemps?.Count ?? 0) > 0 ? "Remplacer l'emploi du temps actuel et contrôler" : "Enregistrer et contrôler", async () =>
            {
                try { var r = await _enregistrer(d.Ens, ScanTS.Creneaux(d.Lignes, d.Ens.MatiereEnseignee ?? d.Ens.Specialty)); d.Ok = true; _etat.Text = $"Emploi du temps de {d.Ens.FullName} enregistré." + (string.IsNullOrEmpty(r) ? "" : "\n" + r); Liste(); Afficher(); }
                catch (Exception ex) { _etat.Text = "Enregistrement impossible : " + ex.Message; }
            }, true); sv.IsEnabled = d.Ens != null && d.Lignes.Count > 0 && _enregistrer != null; B(sv); _form.Children.Add(bas);
            if (av > 0) Texte("Les séances non cochées porteront « à vérifier » et resteront en attente au contrôle.", Brushes.Gray);
        }
        private void Texte(string t, IBrush c, bool gras = false) { var b = new TextBlock { Text = t, TextWrapping = TextWrapping.Wrap, FontSize = 12, FontWeight = gras ? FontWeight.SemiBold : FontWeight.Normal }; if (c != null) b.Foreground = c; _form.Children.Add(b); }
    }
}

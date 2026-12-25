using InspectionApp.Models;
using Jint;
using Microsoft.Extensions.DependencyInjection;
using SkiaSharp;
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Text;
using System.Text.Encodings.Web;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Threading;
using System.Threading.Tasks;
using Tesseract;

namespace InspectionApp.Services.Carnet
{
    /// <summary>
    /// Lecture des tableaux de service scannés. Tesseract (hors ligne) repère la grille ; LeStudio IA (GLM-OCR), s'il
    /// tourne sur la machine, relit la grille recadrée ; Gemini compare à la demande. Le nettoyage et les recoupements
    /// sont dans Resources/scan-service.js, commun aux carnets web, Android et Mac.
    /// </summary>
    public static class ScanTS
    {
        private static readonly object Gate = new();
        private static Engine _engine;
        private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromMinutes(5) };
        private const string Studio = "http://127.0.0.1:8790";

        public static JsonObject Call(JsonObject q)
        {
            lock (Gate)
            {
                if (_engine == null)
                {
                    using var s = typeof(ScanTS).Assembly.GetManifestResourceStream("scan-service.js") ?? throw new FileNotFoundException("Module de lecture absent de l'application.");
                    using var r = new StreamReader(s, Encoding.UTF8);
                    var e = new Engine(); e.Execute(r.ReadToEnd()); e.Execute("function __json(t){ return ScanTS.json(t); }"); _engine = e;
                }
                return JsonNode.Parse(_engine.Invoke("__json", q.ToJsonString(new JsonSerializerOptions { Encoder = JavaScriptEncoder.UnsafeRelaxedJsonEscaping })).AsString()) as JsonObject;
            }
        }

        public sealed class Page { public byte[] Jpeg; public string Source; public JsonArray Mots = new(); public JsonObject Zones; public bool Grille; public JsonObject Fiche; public byte[] Extrait; public string Erreur; public bool Sens; }

        // ── Images ──
        private static byte[] Encode(SKBitmap b, int q = 88) { using var i = SKImage.FromBitmap(b); using var d = i.Encode(SKEncodedImageFormat.Jpeg, q); return d.ToArray(); }
        private static SKBitmap Transforme(SKBitmap b, int w, int h, SKMatrix m)
        {
            var o = new SKBitmap(w, h, SKColorType.Rgba8888, SKAlphaType.Opaque); using var c = new SKCanvas(o); c.Clear(SKColors.White); c.SetMatrix(m);
            using var p = new SKPaint { FilterQuality = SKFilterQuality.High, IsAntialias = true }; c.DrawBitmap(b, 0, 0, p); return o;
        }
        public static SKBitmap Tourner(SKBitmap b, int deg)
        {
            deg = ((deg % 360) + 360) % 360; if (deg == 0) return b.Copy();
            int w = deg % 180 == 0 ? b.Width : b.Height, h = deg % 180 == 0 ? b.Height : b.Width;
            var m = SKMatrix.CreateTranslation(-b.Width / 2f, -b.Height / 2f).PostConcat(SKMatrix.CreateRotationDegrees(deg)).PostConcat(SKMatrix.CreateTranslation(w / 2f, h / 2f));
            return Transforme(b, w, h, m);
        }
        public static byte[] Tourner(byte[] jpeg, int deg) { using var b = SKBitmap.Decode(jpeg); using var r = Tourner(b, deg); return Encode(r); }
        private static SKBitmap Reduire(SKBitmap b, int max)
        {
            var k = (float)max / Math.Max(b.Width, b.Height); return k >= 1 ? b.Copy() : Transforme(b, (int)(b.Width * k), (int)(b.Height * k), SKMatrix.CreateScale(k, k));
        }
        /// <summary>Zone à quatre coins → image droite.</summary>
        private static SKBitmap Recadrer(SKBitmap b, JsonArray q, int largeur)
        {
            var P = q.Select(p => new SKPoint((float)(double)p[0] * b.Width, (float)(double)p[1] * b.Height)).ToArray();
            float W = Math.Max(SKPoint.Distance(P[0], P[1]), SKPoint.Distance(P[3], P[2])), H = Math.Max(SKPoint.Distance(P[0], P[3]), SKPoint.Distance(P[1], P[2])), k = Math.Min(1.6f, largeur / W); W *= k; H *= k;
            // matrice rectangle → quadrilatère, puis son inverse
            float dx1 = P[1].X - P[2].X, dx2 = P[3].X - P[2].X, sx = P[0].X - P[1].X + P[2].X - P[3].X, dy1 = P[1].Y - P[2].Y, dy2 = P[3].Y - P[2].Y, sy = P[0].Y - P[1].Y + P[2].Y - P[3].Y, det = dx1 * dy2 - dx2 * dy1;
            float g = (sx * dy2 - dx2 * sy) / det, h = (dx1 * sy - sx * dy1) / det;
            var m = new SKMatrix((P[1].X - P[0].X + g * P[1].X) / W, (P[3].X - P[0].X + h * P[3].X) / H, P[0].X, (P[1].Y - P[0].Y + g * P[1].Y) / W, (P[3].Y - P[0].Y + h * P[3].Y) / H, P[0].Y, g / W, h / H, 1);
            return m.TryInvert(out var inv) ? Transforme(b, (int)W, (int)H, inv) : null;
        }
        /// <summary>Photo, scan ou PDF → pages.</summary>
        public static async Task<List<Page>> OuvrirAsync(string path)
        {
            var nom = Path.GetFileName(path); var l = new List<Page>();
            if (Path.GetExtension(path).ToLowerInvariant() == ".pdf")
            {
                var ras = App.ServiceProvider?.GetService<IPdfRasterizer>() ?? new PdfRasterizerService();
                foreach (var f in await ras.RenderPagesAsync(path, 220)) { using var b = SKBitmap.Decode(f); if (b != null) { using var r = Reduire(b, 2400); l.Add(new Page { Jpeg = Encode(r), Source = nom }); } try { File.Delete(f); } catch { } }
                return l;
            }
            await Task.Run(() =>
            {
                using var codec = SKCodec.Create(path); if (codec == null) return; using var b = SKBitmap.Decode(codec); if (b == null) return;
                using var r = Reduire(b, 2600); var deg = codec.EncodedOrigin switch { SKEncodedOrigin.RightTop => 90, SKEncodedOrigin.BottomRight => 180, SKEncodedOrigin.LeftBottom => 270, _ => 0 };
                using var t = Tourner(r, deg); l.Add(new Page { Jpeg = Encode(t), Source = nom });
            });
            return l;
        }

        // ── Lecture hors ligne ──
        private static string Tessdata => Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "tessdata");
        private static JsonArray Mots(byte[] jpeg)
        {
            var o = new JsonArray(); using var e = new TesseractEngine(Tessdata, "fra+ara", EngineMode.LstmOnly);
            using var img = Pix.LoadFromMemory(jpeg);
            foreach (var psm in new[] { PageSegMode.SparseText })
            {
                using var p = e.Process(img, psm); using var it = p.GetIterator(); it.Begin();
                var mots = new List<(string T, Rect R)>();
                do { var t = it.GetText(PageIteratorLevel.Word)?.Trim(); if (!string.IsNullOrEmpty(t) && it.TryGetBoundingBox(PageIteratorLevel.Word, out var r)) mots.Add((t, r)); } while (it.Next(PageIteratorLevel.Word));
                // mots voisins d'une même ligne réunis (« 08:00 » « - » « 09:00 »)
                var pris = new bool[mots.Count]; var ordre = Enumerable.Range(0, mots.Count).OrderBy(i => mots[i].R.X1).ToList();
                foreach (var i in ordre)
                {
                    if (pris[i]) continue; pris[i] = true; var g = new List<int> { i }; var R = mots[i].R;
                    foreach (var j in ordre)
                    {
                        if (pris[j]) continue; var r = mots[j].R; int h = Math.Min(R.Height, r.Height), rec = Math.Min(R.Y2, r.Y2) - Math.Max(R.Y1, r.Y1);
                        if (rec < h * 0.5 || r.X1 < R.X1 || r.X1 - R.X2 > Math.Max(R.Height, r.Height) * 0.75) continue;
                        pris[j] = true; g.Add(j); R = Rect.FromCoords(Math.Min(R.X1, r.X1), Math.Min(R.Y1, r.Y1), Math.Max(R.X2, r.X2), Math.Max(R.Y2, r.Y2));
                    }
                    var txt = string.Join(" ", g.Select(k => mots[k].T));
                    o.Add(new JsonObject { ["t"] = new JsonArray(txt), ["x"] = (double)R.X1 / img.Width, ["y"] = (double)R.Y1 / img.Height, ["w"] = (double)R.Width / img.Width, ["h"] = (double)R.Height / img.Height });
                }
            }
            return o;
        }
        private static readonly System.Text.RegularExpressions.Regex Heures = new(@"\d{1,2}\s*(?:[:hH.]\s*\d{2})?\s*[-–—]\s*\d{1,2}");
        /// <summary>
        /// Repère la grille par ses traits et la redresse. Le sens (à l'endroit ou à l'envers) est donné par la bande des
        /// horaires, lue par Tesseract. Les mots de la page servent à reconnaître l'enseignant(e).
        /// </summary>
        public static void Lire(Page p, string cycle, CancellationToken ct)
        {
            using var b = SKBitmap.Decode(p.Jpeg); if (b == null) return;
            foreach (var deg in new[] { 0, 90 })
            {
                ct.ThrowIfCancellationRequested(); using var t = Tourner(b, deg); var q = ScanGrille.Trouver(t); if (q == null) continue;
                var c = q.Select(o => (JsonNode)new JsonArray((double)o.X, (double)o.Y)).ToArray(); using var g = Recadrer(t, new JsonArray(c), 1300); if (g == null) continue;
                using var r = Tourner(g, 180); int n0 = Bande(g), n1 = n0 >= 4 ? 0 : Bande(r); bool envers = n1 > n0;
                p.Extrait = Encode(envers ? r : g, 92); p.Jpeg = Tourner(Encode(t, 92), envers ? 180 : 0); p.Grille = true; p.Sens = Math.Max(n0, n1) >= 3;
                break;
            }
            ct.ThrowIfCancellationRequested();
            if (p.Grille) { try { p.Mots = Mots(p.Jpeg); } catch (Exception ex) { p.Erreur = ex.GetBaseException().Message; } return; }
            foreach (var deg in new[] { 0, 180, 90, 270 })   // page d'identité : le sens où le plus de mots connus apparaissent
            {
                ct.ThrowIfCancellationRequested(); var j = Tourner(p.Jpeg, deg); JsonArray m; try { m = Mots(j); } catch (Exception ex) { p.Erreur = ex.GetBaseException().Message; return; }
                if (m.Any(x => System.Text.RegularExpressions.Regex.IsMatch(x["t"]![0]!.ToString(), "Nom et|Pr[ée]nom|majuscule|المؤسسة|الاسم|تاريخ|رقم"))) { p.Jpeg = j; p.Mots = m; return; }
            }
        }
        /// <summary>Nombre d'horaires (« 08:00-09:00 ») lus dans la première ligne de la grille.</summary>
        private static int Bande(SKBitmap g)
        {
            try
            {
                int h = Math.Max(20, g.Height / 6); using var c = Transforme(g, g.Width * 2, h * 2, SKMatrix.CreateScale(2, 2)); using var e = new TesseractEngine(Tessdata, "fra", EngineMode.LstmOnly); using var img = Pix.LoadFromMemory(Encode(c, 95));
                int n = 0; foreach (var m in new[] { PageSegMode.SparseText, PageSegMode.SingleBlock }) { using var p = e.Process(img, m); n = Math.Max(n, Heures.Matches(p.GetText() ?? "").Count); } return n;
            }
            catch { return 0; }
        }
        /// <summary>Grille lue en tableau (GLM-OCR) → séances. Une seule lecture : tout reste à vérifier.</summary>
        public static bool Tableau(Page p, string tableau, string cycle)
        {
            var f = Call(new JsonObject { ["op"] = "tableaux", ["grille"] = tableau, ["recap"] = "", ["opts"] = new JsonObject { ["cycle"] = cycle } })["fiche"]?.DeepClone() as JsonObject; var h = f?["horaire"] as JsonArray;
            if (h == null || h.Count == 0) return false; foreach (var l in h.OfType<JsonObject>()) l["sur"] = false; p.Fiche = f; return true;
        }
        // ── LeStudio IA (GLM-OCR) ──
        public static async Task<bool> StudioAsync()
        {
            try { using var c = new CancellationTokenSource(2000); return (await Http.GetStringAsync(Studio + "/v1/models", c.Token)).Contains("glm-ocr"); } catch { return false; }
        }
        public static async Task<string> TableauAsync(byte[] jpeg, CancellationToken ct)
        {
            try
            {
                using var b = SKBitmap.Decode(jpeg); using var r = Reduire(b, 1100);
                using var f = new MultipartFormDataContent { { new StringContent("glm-ocr"), "model" }, { new StringContent("fr"), "language" }, { new StringContent("Table Recognition:"), "prompt" } };
                var img = new ByteArrayContent(Encode(r, 92)); img.Headers.ContentType = new("image/jpeg"); f.Add(img, "files", "grille.jpg");
                var rep = await Http.PostAsync(Studio + "/v1/ocr", f, ct); var t = JsonNode.Parse(await rep.Content.ReadAsStringAsync(ct))?["texte"]?.ToString();
                return t != null && (t.Contains("<t") || t.Contains('|')) ? t : null;
            }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
            catch { return null; }
        }

        // ── Gemini ──
        public static bool GeminiPret => App.ServiceProvider?.GetService<IAiReportService>()?.IsGeminiConfigured == true;
        public static async Task<JsonObject> GeminiAsync(Page p, string cycle, CancellationToken ct)
        {
            var ai = App.ServiceProvider?.GetService<IAiReportService>(); var prompt = Call(new JsonObject { ["op"] = "prompt" })["prompt"]!.ToString();
            for (int tour = 0; ; tour++)
            {
                var r = await ai.RecognizeDocumentTextAsync(p.Jpeg, "image/jpeg", ct, prompt); if (!r.Success) throw new InvalidOperationException(r.Error);
                var f = (Call(new JsonObject { ["op"] = "lire", ["texte"] = r.Text, ["opts"] = new JsonObject { ["cycle"] = cycle } })["fiches"] as JsonArray)?.FirstOrDefault()?.DeepClone() as JsonObject;
                var rot = (int?)f?["rotation"] ?? 0; if (rot != 0 && tour == 0) { p.Jpeg = Tourner(p.Jpeg, rot); continue; }
                if ((f?["horaire"] as JsonArray)?.Count is null or 0) throw new InvalidOperationException("Gemini n'a pas trouvé d'emploi du temps sur cette page.");
                return f;
            }
        }
        public static JsonObject Fusion(JsonObject a, JsonObject b) => b == null ? a : Call(new JsonObject { ["op"] = "fusion", ["a"] = a.DeepClone(), ["b"] = b.DeepClone() })["fiche"]!.DeepClone() as JsonObject;

        // ── Enseignant(e)s ──
        public static string Ppr(Teacher t) => (t.Matricule ?? "").StartsWith("TMP") ? "" : t.Matricule ?? "";
        public static JsonArray Ens(IEnumerable<Teacher> l) => new(l.Select(t => (JsonNode)new JsonObject { ["id"] = t.Id.ToString(), ["nom"] = t.FullName, ["nomAr"] = ((t.LastNameAr ?? "") + " " + (t.FirstNameAr ?? "")).Trim(), ["ppr"] = Ppr(t), ["etablissementId"] = t.EstablishmentId.ToString() }).ToArray());
        public static (string Id, bool Sur) Qui(Page p, JsonArray ens)
        {
            var tx = new JsonArray(p.Mots.Select(m => (JsonNode)m["t"]![0]!.ToString()).Append((JsonNode)Path.GetFileNameWithoutExtension(p.Source)).ToArray());
            var e = Call(new JsonObject { ["op"] = "reconnaitre", ["textes"] = tx, ["ens"] = ens.DeepClone(), ["ctx"] = new JsonObject() })["ens"] as JsonObject;
            return e == null ? ("", false) : (e["id"]!.ToString(), (bool)e["sur"]);
        }
        public static List<TimetableSlot> Creneaux(IEnumerable<JsonObject> lignes, string matiere)
        {
            var h = Call(new JsonObject { ["op"] = "enregistrer", ["matiere"] = matiere ?? "", ["horaire"] = new JsonArray(lignes.Select(x => x.DeepClone()).ToArray()) })["horaire"] as JsonArray;
            return CarnetExchange.SlotsIn(h.OfType<JsonObject>());
        }
    }
}

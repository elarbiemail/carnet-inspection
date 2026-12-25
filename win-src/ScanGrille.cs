using SkiaSharp;
using System;
using System.Collections.Generic;
using System.Linq;

namespace InspectionApp.Services.Carnet
{
    /// <summary>
    /// Repère la grille « جدول الحصص » par ses traits, sans lire le texte : un cadre large d'au moins une demi-page
    /// contenant de 45 à 95 cases (9 colonnes × 7 lignes en général). Fonctionne à l'endroit comme à l'envers.
    /// </summary>
    internal static class ScanGrille
    {
        /// <summary>Quatre coins (haut gauche, haut droit, bas droit, bas gauche) en fractions de la page, ou null.</summary>
        public static SKPoint[] Trouver(SKBitmap src)
        {
            var k = 1200f / Math.Max(src.Width, src.Height); int W = (int)(src.Width * k), H = (int)(src.Height * k);
            using var s = src.Resize(new SKImageInfo(W, H, SKColorType.Rgba8888, SKAlphaType.Opaque), SKFilterQuality.Medium); if (s == null) return null;
            var px = s.GetPixelSpan(); int rb = s.RowBytes; var g = new int[W * H];
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { int p = y * rb + x * 4; g[y * W + x] = (px[p] * 3 + px[p + 1] * 6 + px[p + 2]) / 10; }
            // encre : plus sombre que le papier voisin (moyenne 25 × 25 par image intégrale)
            var I = new long[(W + 1) * (H + 1)]; for (int y = 0; y < H; y++) { long l = 0; for (int x = 0; x < W; x++) { l += g[y * W + x]; I[(y + 1) * (W + 1) + x + 1] = I[y * (W + 1) + x + 1] + l; } }
            var b = new bool[W * H];
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++)
            {
                int x0 = Math.Max(0, x - 12), x1 = Math.Min(W, x + 13), y0 = Math.Max(0, y - 12), y1 = Math.Min(H, y + 13); long t = I[y1 * (W + 1) + x1] - I[y0 * (W + 1) + x1] - I[y1 * (W + 1) + x0] + I[y0 * (W + 1) + x0];
                b[y * W + x] = g[y * W + x] < t / ((x1 - x0) * (y1 - y0)) - 10;
            }
            // traits : longues suites d'encre, avec un pixel de tolérance pour l'inclinaison
            int L = (int)(W * 0.035), V = (int)(L * 0.7); var m = new bool[W * H];
            bool Bh(int x, int y) => b[y * W + x] || (y > 0 && b[(y - 1) * W + x]) || (y < H - 1 && b[(y + 1) * W + x]);
            bool Bv(int x, int y) => b[y * W + x] || (x > 0 && b[y * W + x - 1]) || (x < W - 1 && b[y * W + x + 1]);
            for (int y = 0; y < H; y++) { int d = -1; for (int x = 0; x <= W; x++) { bool on = x < W && Bh(x, y); if (on && d < 0) d = x; if (!on && d >= 0) { if (x - d >= L) for (int i = d; i < x; i++) m[y * W + i] = true; d = -1; } } }
            for (int x = 0; x < W; x++) { int d = -1; for (int y = 0; y <= H; y++) { bool on = y < H && Bv(x, y); if (on && d < 0) d = y; if (!on && d >= 0) { if (y - d >= V) for (int i = d; i < y; i++) m[i * W + x] = true; d = -1; } } }
            var M = new bool[W * H]; for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) if (m[y * W + x]) for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) { int X = x + dx, Y = y + dy; if (X >= 0 && Y >= 0 && X < W && Y < H) M[Y * W + X] = true; }
            // cadres (traits reliés), puis cases blanches enfermées dans chaque cadre
            var lab = new int[W * H]; int n = 0; (int N, SKPoint[] Q) best = (0, null); var pile = new Stack<int>();
            for (int p0 = 0; p0 < W * H; p0++)
            {
                if (!M[p0] || lab[p0] != 0) continue; n++; int xa = W, xb = 0, ya = H, yb = 0; int[] e = { int.MaxValue, int.MinValue, int.MinValue, int.MaxValue }; var q = new SKPoint[4]; lab[p0] = n; pile.Push(p0);
                while (pile.Count > 0)
                {
                    int p = pile.Pop(), x = p % W, y = p / W; xa = Math.Min(xa, x); xb = Math.Max(xb, x); ya = Math.Min(ya, y); yb = Math.Max(yb, y);
                    if (x + y < e[0]) { e[0] = x + y; q[0] = new(x, y); } if (x - y > e[1]) { e[1] = x - y; q[1] = new(x, y); } if (x + y > e[2]) { e[2] = x + y; q[2] = new(x, y); } if (x - y < e[3]) { e[3] = x - y; q[3] = new(x, y); }
                    for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) { int X = x + dx, Y = y + dy, r = Y * W + X; if (X >= 0 && Y >= 0 && X < W && Y < H && M[r] && lab[r] == 0) { lab[r] = n; pile.Push(r); } }
                }
                int w = xb - xa + 1, h = yb - ya + 1; if (w < W * 0.5 || h < H * 0.12 || h > H * 0.45) continue;
                var vu = new bool[w * h]; int cases = 0;
                for (int c0 = 0; c0 < w * h; c0++)
                {
                    if (vu[c0] || lab[(c0 / w + ya) * W + c0 % w + xa] == n) continue; int a = 0, cxa = w, cxb = 0, cya = h, cyb = 0; vu[c0] = true; pile.Push(c0);
                    while (pile.Count > 0)
                    {
                        int c = pile.Pop(), x = c % w, y = c / w; a++; cxa = Math.Min(cxa, x); cxb = Math.Max(cxb, x); cya = Math.Min(cya, y); cyb = Math.Max(cyb, y);
                        void Va(int X, int Y) { if (X < 0 || Y < 0 || X >= w || Y >= h) return; int r = Y * w + X; if (vu[r] || lab[(Y + ya) * W + X + xa] == n) return; vu[r] = true; pile.Push(r); }
                        Va(x - 1, y); Va(x + 1, y); Va(x, y - 1); Va(x, y + 1);
                    }
                    if (a > w * h * 0.004 && cxb - cxa < w * 0.4 && cyb - cya < h * 0.35 && cxa > 0 && cya > 0) cases++;
                }
                if (cases is >= 45 and <= 95 && cases > best.N) best = (cases, q.Select(p => new SKPoint(p.X / W, p.Y / H)).ToArray());
            }
            return best.Q;
        }
    }
}

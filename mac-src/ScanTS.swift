import Foundation
import AppKit
import CoreImage
import CoreImage.CIFilterBuiltins
import JavaScriptCore
import PDFKit
import Vision

/// Lecture des tableaux de service photographiés ou scannés.
/// 1. Image redressée (sens de lecture, perspective, ombres). 2. Apple Vision : mots et positions, hors ligne.
/// 3. LeStudio IA (GLM-OCR, sur ce Mac) : seconde lecture de la grille recadrée, si LeStudio est ouvert.
/// 4. Gemini, seulement à la demande. Le recoupement des lectures est dans Resources/scan-service.js, commun à toutes les versions.
enum ScanTS {
    struct Failure: LocalizedError { let message: String; var errorDescription: String? { message } }

    // MARK: Moteur commun

    private static let verrou = NSLock()
    private static let ctx: JSContext? = {
        guard let u = Bundle.main.url(forResource: "scan-service", withExtension: "js"), let src = try? String(contentsOf: u, encoding: .utf8), let c = JSContext() else { return nil }
        c.evaluateScript(src); return c.exception == nil ? c : nil
    }()
    static func call(_ q: [String: Any]) -> [String: Any] {
        verrou.lock(); defer { verrou.unlock() }
        guard let c = ctx, let d = try? JSONSerialization.data(withJSONObject: q), let s = String(data: d, encoding: .utf8),
              let r = c.evaluateScript("(function(t){ return ScanTS.json(t); })")?.call(withArguments: [s])?.toString(),
              let o = r.data(using: .utf8), let j = try? JSONSerialization.jsonObject(with: o) as? [String: Any] else { c_exception(); return [:] }
        return j
    }
    private static func c_exception() { if let e = ctx?.exception { NSLog("scan-service : %@", e.toString() ?? ""); ctx?.exception = nil } }

    // MARK: Image

    private static let ci = CIContext()
    private static func cg(_ i: CIImage) -> CGImage? { ci.createCGImage(i, from: i.extent.integral) }
    private static func reduire(_ g: CGImage, _ max: CGFloat) -> CGImage {
        let k = max / CGFloat(Swift.max(g.width, g.height)); if k >= 1 { return g }
        return cg(CIImage(cgImage: g).applyingFilter("CILanczosScaleTransform", parameters: ["inputScale": k])) ?? g
    }
    static func tourner(_ g: CGImage, _ o: CGImagePropertyOrientation) -> CGImage { o == .up ? g : (cg(CIImage(cgImage: g).oriented(o)) ?? g) }

    /// Sens de lecture : direction moyenne des lignes de texte reconnues.
    private static func sens(_ g: CGImage) -> CGImagePropertyOrientation {
        let p = reduire(g, 1300)
        let r = VNRecognizeTextRequest(); r.recognitionLevel = .accurate; r.recognitionLanguages = ["ar-SA", "fr-FR"]; r.usesLanguageCorrection = false
        try? VNImageRequestHandler(cgImage: p, options: [:]).perform([r])
        var x = 0.0, y = 0.0
        for o in r.results ?? [] {
            guard let c = o.topCandidates(1).first, c.string.count > 2 else { continue }
            let dx = Double(o.topRight.x - o.topLeft.x) * Double(p.width), dy = Double(o.topRight.y - o.topLeft.y) * Double(p.height)
            let l = max(1, hypot(dx, dy)), w = Double(c.string.count) * Double(c.confidence)
            x += dx / l * w; y += dy / l * w
        }
        if abs(x) >= abs(y) { return x >= 0 ? .up : .down }
        return y > 0 ? .right : .left
    }
    /// Photo : feuille détectée, perspective corrigée, ombres atténuées ; puis page remise à l'endroit.
    static func affiner(_ g0: CGImage) -> CGImage {
        var g = g0
        let r = VNDetectDocumentSegmentationRequest()
        try? VNImageRequestHandler(cgImage: g, options: [:]).perform([r])
        if let q = r.results?.first, q.confidence > 0.85 {
            let W = CGFloat(g.width), H = CGFloat(g.height)
            func v(_ p: CGPoint) -> CIVector { CIVector(x: p.x * W, y: p.y * H) }
            let pts = [q.topLeft, q.topRight, q.bottomRight, q.bottomLeft]
            var aire: CGFloat = 0; for i in 0..<4 { let a = pts[i], b = pts[(i + 1) % 4]; aire += a.x * b.y - b.x * a.y }
            aire = abs(aire) / 2
            if aire > 0.25 && aire < 0.96 {
                let out = CIImage(cgImage: g).applyingFilter("CIPerspectiveCorrection", parameters: ["inputTopLeft": v(q.topLeft), "inputTopRight": v(q.topRight), "inputBottomRight": v(q.bottomRight), "inputBottomLeft": v(q.bottomLeft)])
                if let c = cg(out) { g = c }
                // éclairage inégal d'une photo : l'image est divisée par son fond flou
                let i = CIImage(cgImage: g), s = Double(max(g.width, g.height)) / 40
                let fond = i.clampedToExtent().applyingFilter("CIGaussianBlur", parameters: ["inputRadius": s]).cropped(to: i.extent)
                if s > 1, let c = cg(fond.applyingFilter("CIDivideBlendMode", parameters: ["inputBackgroundImage": i]).cropped(to: i.extent)), moyenne(c) > 0.55 { g = c }
            }
        }
        return tourner(g, sens(g))
    }
    private static func moyenne(_ g: CGImage) -> Double {
        let i = CIImage(cgImage: g); let o = i.applyingFilter("CIAreaAverage", parameters: [kCIInputExtentKey: CIVector(cgRect: i.extent)])
        var p = [UInt8](repeating: 0, count: 4); ci.render(o, toBitmap: &p, rowBytes: 4, bounds: CGRect(x: 0, y: 0, width: 1, height: 1), format: .RGBA8, colorSpace: nil)
        return Double(Int(p[0]) + Int(p[1]) + Int(p[2])) / 765
    }
    static func jpeg(_ g: CGImage, _ q: Double = 0.85) -> Data? { NSBitmapImageRep(cgImage: g).representation(using: .jpeg, properties: [.compressionFactor: q]) }
    /// Images d'un fichier (photo ou pages d'un PDF, 260 ppp environ).
    static func images(_ url: URL) -> [CGImage] {
        if Ocr.isPDF(url) || ((try? FileHandle(forReadingFrom: url).read(upToCount: 4)) ?? nil) == Data("%PDF".utf8) {
            guard let doc = PDFDocument(url: url) else { return [] }
            return (0..<min(doc.pageCount, 80)).compactMap { i in
                guard let p = doc.page(at: i) else { return nil }
                let b = p.bounds(for: .mediaBox), k = 2400 / max(b.width, b.height), s = CGSize(width: b.width * k, height: b.height * k)
                return Ocr.cgImage(p.thumbnail(of: p.rotation % 180 == 0 ? s : CGSize(width: s.height, height: s.width), for: .mediaBox))
            }
        }
        guard let i = CIImage(contentsOf: url, options: [.applyOrientationProperty: true]), let g = cg(i) else { return [] }
        return [reduire(g, 3000)]
    }

    // MARK: Lecture

    private static func passe(_ g: CGImage, _ langues: [String], _ z: CGRect) -> [[String: Any]] {
        var c = g
        if z.width < 1 || z.height < 1 {
            let W = CGFloat(g.width), H = CGFloat(g.height)
            guard let d = g.cropping(to: CGRect(x: z.minX * W, y: z.minY * H, width: z.width * W, height: z.height * H).integral) else { return [] }
            c = d; let k = min(2, 4000 / CGFloat(max(d.width, d.height)))
            if k > 1.1, let e = cg(CIImage(cgImage: d).applyingFilter("CILanczosScaleTransform", parameters: ["inputScale": k])) { c = e }
        }
        let r = VNRecognizeTextRequest(); r.recognitionLevel = .accurate; r.recognitionLanguages = langues; r.usesLanguageCorrection = false; r.minimumTextHeight = 0.005
        try? VNImageRequestHandler(cgImage: c, options: [:]).perform([r])
        return (r.results ?? []).map { o in
            let b = o.boundingBox
            return ["t": o.topCandidates(3).map(\.string), "x": Double(z.minX + b.minX * z.width), "y": Double(z.minY + (1 - b.maxY) * z.height),
                    "w": Double(b.width * z.width), "h": Double(b.height * z.height)]
        }
    }
    private static func points(_ v: Any?) -> [CGPoint]? {
        guard let a = v as? [[Double]], a.count == 4 else { return nil }
        return a.map { CGPoint(x: $0[0], y: $0[1]) }
    }
    static func recadrer(_ g: CGImage, _ q: [CGPoint], largeur: CGFloat) -> CGImage? {
        let W = CGFloat(g.width), H = CGFloat(g.height)
        func v(_ p: CGPoint) -> CIVector { CIVector(x: p.x * W, y: (1 - p.y) * H) }
        let o = CIImage(cgImage: g).applyingFilter("CIPerspectiveCorrection", parameters: ["inputTopLeft": v(q[0]), "inputTopRight": v(q[1]), "inputBottomRight": v(q[2]), "inputBottomLeft": v(q[3])])
        guard let c = cg(o) else { return nil }
        let k = largeur / CGFloat(c.width); return k >= 1 ? c : cg(CIImage(cgImage: c).applyingFilter("CILanczosScaleTransform", parameters: ["inputScale": k]))
    }

    /// Résultat de la lecture d'une page.
    struct Lecture { var mots: [[String: Any]] = []; var grille = false; var fiche: [String: Any] = [:]; var extrait: CGImage? = nil; var textes: [String] = [] }

    /// Lecture hors ligne (Apple Vision) ; `tableau` : seconde lecture de la grille, si elle est connue.
    static func lire(_ g: CGImage, cycle: String) -> Lecture {
        var l = Lecture(); let u = CGRect(x: 0, y: 0, width: 1, height: 1)
        l.mots = passe(g, ["en-US", "fr-FR"], u) + passe(g, ["ar-SA"], u)
        l.textes = l.mots.compactMap { ($0["t"] as? [String])?.first }
        var z = call(["op": "zones", "mots": l.mots])
        if let q = points(z["grille"]) {
            let x0 = q.map(\.x).min()!, x1 = q.map(\.x).max()!, y0 = q.map(\.y).min()!, y1 = q.map(\.y).max()!
            let r = CGRect(x: x0, y: y0, width: x1 - x0, height: y1 - y0)
            l.mots += passe(g, ["en-US", "fr-FR"], r) + passe(g, ["ar-SA"], r)
            z = call(["op": "zones", "mots": l.mots])
            l.extrait = recadrer(g, points(z["grille"]) ?? q, largeur: 1600)
        }
        relire(&l, tableau: nil, cycle: cycle)
        return l
    }
    static func relire(_ l: inout Lecture, tableau: String?, cycle: String) {
        var o: [String: Any] = ["cycle": cycle]; if let t = tableau { o["tableau"] = t }
        let r = call(["op": "mots", "mots": l.mots, "opts": o])
        l.grille = r["grille"] as? Bool ?? false
        l.fiche = r["fiche"] as? [String: Any] ?? [:]
    }

    // MARK: LeStudio IA (GLM-OCR)

    static func studioDisponible() async -> Bool {
        guard let u = URL(string: Ai.localUrl("lestudio") + "/v1/models") else { return false }
        var r = URLRequest(url: u); r.timeoutInterval = 2
        guard let (d, _) = try? await URLSession.shared.data(for: r), let s = String(data: d, encoding: .utf8) else { return false }
        return s.contains("glm-ocr")
    }
    static func tableau(_ g: CGImage) async -> String? {
        let p = reduire(g, 1100)
        guard let u = URL(string: Ai.localUrl("lestudio") + "/v1/ocr"), let d = jpeg(p, 0.92) else { return nil }
        let b = "carnet-" + UUID().uuidString; var body = Data()
        func champ(_ n: String, _ v: String) { body.append(Data("--\(b)\r\nContent-Disposition: form-data; name=\"\(n)\"\r\n\r\n\(v)\r\n".utf8)) }
        champ("model", "glm-ocr"); champ("language", "fr"); champ("prompt", "Table Recognition:")
        body.append(Data("--\(b)\r\nContent-Disposition: form-data; name=\"files\"; filename=\"grille.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".utf8)); body.append(d); body.append(Data("\r\n--\(b)--\r\n".utf8))
        var r = URLRequest(url: u); r.httpMethod = "POST"; r.timeoutInterval = 240; r.httpBody = body
        r.setValue("multipart/form-data; boundary=\(b)", forHTTPHeaderField: "Content-Type"); r.setValue("Carnet d'Inspection", forHTTPHeaderField: "x-appli")
        guard let (o, _) = try? await URLSession.shared.data(for: r), let j = try? JSONSerialization.jsonObject(with: o) as? [String: Any], let t = j["texte"] as? String else { return nil }
        return t.contains("<t") || t.contains("|") ? t : nil
    }

    // MARK: Gemini (à la demande)

    static func gemini(_ g: CGImage, cycle: String) async throws -> [String: Any] {
        let k = Ai.geminiKey; guard !k.isEmpty else { throw Failure(message: "Ajoutez votre clé Gemini dans Réglages ▸ Assistant IA.") }
        guard let d = jpeg(reduire(g, 2200)) else { throw Failure(message: "Image illisible.") }
        let prompt = call(["op": "prompt"])["prompt"] as? String ?? ""
        let body: [String: Any] = ["contents": [["role": "user", "parts": [["inlineData": ["mimeType": "image/jpeg", "data": d.base64EncodedString()]], ["text": prompt]]]], "generationConfig": ["temperature": 0, "responseMimeType": "application/json"]]
        var r = URLRequest(url: URL(string: "https://generativelanguage.googleapis.com/v1beta/models/\(Ai.GEMINI_MODEL):generateContent")!)
        r.httpMethod = "POST"; r.timeoutInterval = 120; r.setValue("application/json", forHTTPHeaderField: "Content-Type"); r.setValue(k, forHTTPHeaderField: "x-goog-api-key")
        r.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (o, rep) = try await URLSession.shared.data(for: r); let code = (rep as? HTTPURLResponse)?.statusCode ?? 0
        let j = (try? JSONSerialization.jsonObject(with: o) as? [String: Any]) ?? [:]
        guard (200..<300).contains(code) else {
            throw Failure(message: code == 429 ? "Quota Gemini atteint : la lecture hors ligne est conservée." : "Gemini (\(code)) : " + (((j["error"] as? [String: Any])?["message"] as? String) ?? "erreur"))
        }
        let ps = (((j["candidates"] as? [[String: Any]])?.first?["content"] as? [String: Any])?["parts"] as? [[String: Any]]) ?? []
        let l = call(["op": "lire", "texte": ps.compactMap { $0["text"] as? String }.joined(), "opts": ["cycle": cycle]])["fiches"] as? [[String: Any]] ?? []
        guard let f = l.first, !((f["horaire"] as? [Any]) ?? []).isEmpty else { throw Failure(message: "Gemini n'a pas trouvé d'emploi du temps sur cette page.") }
        return f
    }
    static func fusion(_ a: [String: Any], _ b: [String: Any]) -> [String: Any] { call(["op": "fusion", "a": a, "b": b])["fiche"] as? [String: Any] ?? a }
}

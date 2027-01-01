import XCTest

/// Recorre la app como lo haría una persona, con la cámara simulada al otro lado, y deja una captura de cada paso.
final class Paseo: XCTestCase {
    private let app = XCUIApplication()
    private let home = XCUIApplication(bundleIdentifier: "com.apple.springboard")
    private let out = ProcessInfo.processInfo.environment["CAPTURAS"] ?? "/tmp/capturas"
    private static var n = 0

    /// La app siempre tiene algo moviéndose, y XCTest esperaría un minuto en cada paso a que se quedara quieta.
    private static let sinEsperas: Void = {
        guard let c = objc_getClass("XCUIApplicationProcess") as? AnyClass else { return }
        for (s, r) in [("waitForQuiescenceIncludingAnimationsIdle:isPreEvent:", #selector(Paseo.nada(_:isPreEvent:))), ("waitForQuiescenceIncludingAnimationsIdle:", #selector(Paseo.nada(_:)))] {
            if let m = class_getInstanceMethod(c, Selector((s))), let n = class_getInstanceMethod(Paseo.self, r) { method_setImplementation(m, method_getImplementation(n)) }
        }
    }()
    @objc private func nada(_ a: Bool, isPreEvent b: Bool) {}
    @objc private func nada(_ a: Bool) {}

    override func setUp() {
        _ = Self.sinEsperas; continueAfterFailure = true
        try? FileManager.default.createDirectory(atPath: out, withIntermediateDirectories: true)
        app.launchEnvironment["ALPHA_CAMERA"] = "127.0.0.1"
    }

    private func wait(_ s: TimeInterval) { Thread.sleep(forTimeInterval: s) }
    private func shot(_ name: String, after s: TimeInterval = 2.5) {
        wait(s); Self.n += 1
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: String(format: "%@/%02d-%@.png", out, Self.n, name)))
    }
    private func tree(_ name: String, _ a: XCUIApplication? = nil) { try? (a ?? app).debugDescription.write(toFile: "\(out)/arbol-\(name).txt", atomically: true, encoding: .utf8) }
    private func any(_ format: String, _ text: String) -> XCUIElement { app.descendants(matching: .any).matching(NSPredicate(format: format, text)).firstMatch }

    /// Un botón con ese texto y, si no lo hay, cualquier cosa que lo diga.
    @discardableResult
    private func tap(_ text: String, wait s: TimeInterval = 10) -> Bool {
        let b = app.buttons.matching(NSPredicate(format: "label ==[c] %@", text)).firstMatch; let e = b.waitForExistence(timeout: min(s, 3)) ? b : any("label CONTAINS[c] %@", text)
        guard e.waitForExistence(timeout: s) else { XCTFail("no está «\(text)»"); tree("falta-\(text.prefix(14))"); return false }
        e.tap(); return true
    }
    private func back() { tap("Back", wait: 5); wait(1.5) }
    private func allow() { let b = home.buttons["Allow Full Access"]; if b.waitForExistence(timeout: 10) { b.tap() } }
    private func until(_ text: String, _ s: TimeInterval) { _ = any("label CONTAINS[c] %@", text).waitForExistence(timeout: s) }

    func test1Copiar() {
        app.launch()
        shot("inicio", after: 7)
        if tap("Settings") { shot("ajustes"); app.swipeUp(); wait(1); app.swipeUp(); app.swipeUp(); shot("ajustes-final"); back() }
        if tap("Cable") { shot("cable", after: 4); back() }
        if tap("Wi-Fi") { shot("wifi", after: 5) }
        guard tap("current camera network") else { return }
        shot("conectando", after: 1.5); until("Download", 30); shot("galeria", after: 8)
        if tap("DSC04103") { shot("visor", after: 7); tree("visor"); back() }
        if tap("Download") { allow(); shot("copiando", after: 1.5); until("All files copied", 120); shot("copiado"); tree("copiado"); tap("Back") }
        shot("galeria-copiada", after: 3)
        if tap("Calendar") { shot("calendario", after: 3); tap("Activity"); shot("actividad", after: 3); back() }
        if tap("By subject") { shot("temas", after: 3); tree("temas") }
    }

    func test2Editar() {
        app.launch(); wait(5)
        guard tap("Edit") else { return }
        shot("editar", after: 5)
        if tap("LUTs") { shot("luts", after: 4); if tap("Choose a video") { pick("video", 1, "selector-video"); wait(8); shot("revelado-antes", after: 6); tree("revelado"); develop(); back() } }
        if tap("Double exposure") { shot("doble", after: 4); if tap("Choose photos") { pick("foto", 2, "selector-fotos"); shot("doble-hecha", after: 14); tree("doble-hecha"); if tap("Save") { allow(); shot("doble-guardada", after: 14) } } }
    }
    private func pick(_ what: String, _ n: Int, _ name: String) {
        wait(6); shot(name); tree(name)
        let l = app.images.matching(NSPredicate(format: what == "video" ? "label BEGINSWITH[c] 'video'" : "label BEGINSWITH[c] 'photo'"))
        guard l.firstMatch.waitForExistence(timeout: 10) else { XCTFail("selector vacío"); return }
        for i in 0..<n { l.element(boundBy: i).tap(); wait(1) }
        if n > 1 { tap("Add", wait: 5) }
    }
    private func develop() {
        if app.staticTexts["Not log"].exists, tap("Not log", wait: 4) { wait(2); tree("curvas"); shot("curvas"); tap("S-Log3", wait: 4) }
        if tap("Portra 400", wait: 6) { shot("revelado", after: 5) }
        if tap("Export", wait: 4) { allow(); shot("exportando", after: 2); until("Saved", 60); shot("exportado"); tree("exportado") }
    }

    func test3Disparar() {
        app.launch(); wait(5)
        guard tap("Shoot") else { return }
        shot("disparar", after: 4); guard tap("Connect") else { return }
        wait(3); guard tap("current camera network") else { return }
        shot("directo", after: 14); tree("directo")
        XCUIDevice.shared.orientation = .landscapeLeft; shot("directo-girado", after: 4); XCUIDevice.shared.orientation = .portrait
    }

    func test4Ordenar() {
        app.launch(); wait(5)
        guard tap("Settings") else { return }
        wait(2); app.swipeUp(); wait(1); guard tap("Tidy up photos") else { return }
        allow(); shot("ordenar", after: 20); tree("ordenar")
    }
}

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
        app.launchEnvironment["ALPHA_PICK"] = "/tmp/a.jpg,/tmp/b.jpg,/tmp/log.mp4"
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
    /// iOS pregunta la primera vez que se guarda algo, y eso puede tardar.
    private func allow(_ s: TimeInterval = 6) { let b = home.buttons["Allow Full Access"]; if b.waitForExistence(timeout: s) { wait(1); b.tap(); wait(1) } }
    /// Espera a que lo ponga en la pantalla. Si entretanto iOS pregunta por Fotos, se le contesta.
    @discardableResult
    private func until(_ text: String, _ s: TimeInterval, yes: Bool = true) -> Bool {
        let e = any("label CONTAINS[c] %@", text), b = home.buttons["Allow Full Access"]; let end = Date() + s
        while Date() < end { if e.exists { return true }; if yes && b.exists { b.tap() }; wait(0.5) }
        return e.exists
    }

    func test1Copiar() {
        app.launch()
        shot("inicio", after: 7)
        if tap("Settings") { shot("ajustes"); app.swipeUp(); wait(1); app.swipeUp(); app.swipeUp(); shot("ajustes-final"); back() }
        if tap("Cable") { shot("cable", after: 4); back() }
        if tap("Wi-Fi") { shot("wifi", after: 5) }
        guard tap("current camera network") else { return }
        shot("conectando", after: 1.5); until("Download", 30); shot("galeria", after: 8)
        if tap("DSC04103") { shot("visor", after: 7); tree("visor"); back() }
        if tap("Download") { allow(60); shot("copiando", after: 3); until("All files copied", 120); shot("copiado"); tree("copiado"); tap("Back") }
        shot("galeria-copiada", after: 3)
        if tap("Calendar") { shot("calendario", after: 3); tap("Activity"); shot("actividad", after: 3); back() }
        if tap("By subject") { shot("temas", after: 3); tree("temas") }
    }

    func test2Editar() {
        app.launch(); wait(5)
        guard tap("Edit") else { return }
        shot("editar", after: 5)
        if tap("LUTs") { shot("luts", after: 4); if tap("Choose a video") { shot("revelado-antes", after: 14); tree("revelado"); develop(); back(); wait(1); if !app.buttons["Double exposure"].exists { back() } } }
    }
    func test5Doble() {
        app.launch(); wait(5)
        guard tap("Edit") else { return }
        wait(3); guard tap("Double exposure") else { return }
        shot("doble", after: 4); guard tap("Choose photos") else { return }
        shot("doble-hecha", after: 16); tree("doble-hecha")
        for s in ["Double", "Echo", "Inks"] where app.descendants(matching: .any)[s].exists { tap(s, wait: 3); shot("doble-\(s)", after: 4) }
        if tap("Save") { allow(); until("Saved", 40); shot("doble-guardada", after: 3); tree("doble-guardada") }
    }
    private func develop() {
        if app.staticTexts["Not log"].exists, tap("Not log", wait: 4) { wait(2); tree("curvas"); shot("curvas"); tap("S-Log3", wait: 4) }
        if tap("Contrast", wait: 6) { shot("revelado", after: 5) }
        if tap("Export", wait: 4) { allow(); shot("exportando", after: 2); until("Saved", 60); shot("exportado"); tree("exportado"); if app.buttons["Cancel"].exists { tap("Cancel", wait: 2) } }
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
        findTidy(); guard tap("Tidy up photos") else { return }
        allow(3); shot("ordenando", after: 3); wait(35); shot("ordenar"); tree("ordenar")
    }
    private func findTidy() {
        wait(2)
        // Cada deslizamiento avanza lo que quiere: se baja hasta tenerlo delante.
        let b = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] %@", "Tidy up photos")).firstMatch
        for _ in 0..<8 { if b.exists && b.isHittable { break }; app.swipeUp(velocity: .slow); wait(1.5) }
    }

    /// Lo que pasa si a iOS se le dice que no, o que solo algunas fotos.
    func test6SinPermiso() {
        app.resetAuthorizationStatus(for: .photos); app.launch(); wait(5)
        guard tap("Settings") else { return }
        findTidy(); guard tap("Tidy up photos") else { return }
        answer("Don"); let said = until("full access", 15, yes: false); shot("sin-permiso", after: 1); tree("sin-permiso"); XCTAssert(said, "no explica que falta el permiso")
    }
    func test7Limitado() {
        app.resetAuthorizationStatus(for: .photos); app.launch(); wait(5)
        guard tap("Edit") else { return }
        wait(3); guard tap("Double exposure") else { return }
        wait(3); guard tap("Choose photos") else { return }
        wait(16); guard tap("Save") else { return }
        answer("Limit"); shot("limitado", after: 4); tree("limitado", home); tree("limitado-app")
        for a in [app, home] { let b = a.buttons.matching(NSPredicate(format: "label IN {'Done', 'Add', 'Select', 'Confirm'}")).firstMatch; if b.waitForExistence(timeout: 4) { b.tap(); break } }
        let saved = until("Photo saved", 40, yes: false); shot("limitado-guardada", after: 2); tree("limitado-guardada"); XCTAssert(saved, "con acceso limitado no se guarda")
    }
    private func answer(_ start: String) {
        let b = home.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", start)).firstMatch
        if b.waitForExistence(timeout: 30) { wait(1); b.tap() } else { XCTFail("iOS no ha preguntado por Fotos") }
    }
}

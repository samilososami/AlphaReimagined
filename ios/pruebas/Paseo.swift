import XCTest

/// Recorre la app como lo haría una persona, con la cámara simulada al otro lado, y deja una captura de cada paso.
final class Paseo: XCTestCase {
    private let app = XCUIApplication()
    private let out = ProcessInfo.processInfo.environment["CAPTURAS"] ?? "/tmp/capturas"
    private static var n = 0

    override func setUp() {
        continueAfterFailure = true
        try? FileManager.default.createDirectory(atPath: out, withIntermediateDirectories: true)
        app.launchEnvironment["ALPHA_CAMERA"] = "127.0.0.1"
    }

    private func shot(_ name: String, after s: TimeInterval = 1.2) {
        Thread.sleep(forTimeInterval: s); Self.n += 1
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: String(format: "%@/%02d-%@.png", out, Self.n, name)))
    }

    @discardableResult
    private func tap(_ text: String, wait: TimeInterval = 8) -> Bool {
        let e = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", text)).firstMatch
        guard e.waitForExistence(timeout: wait) else {
            XCTFail("no está «\(text)»"); try? app.debugDescription.write(toFile: "\(out)/falta-\(Self.n)-\(text.prefix(12)).txt", atomically: true, encoding: .utf8); return false
        }
        e.tap(); return true
    }

    private func tree(_ name: String) { try? app.debugDescription.write(toFile: "\(out)/arbol-\(name).txt", atomically: true, encoding: .utf8) }
    private func back() { tap("Back", wait: 4) }

    func testPaseo() {
        app.launch()
        shot("inicio", after: 7); tree("inicio")
        if tap("Settings") { shot("ajustes"); app.swipeUp(); shot("ajustes-2"); app.swipeUp(); app.swipeUp(); shot("ajustes-3"); app.swipeDown(); app.swipeDown(); app.swipeDown(); back() }
        if tap("Bluetooth") { shot("bluetooth", after: 2); back() }
        if tap("Wi-Fi") { shot("wifi", after: 3); tree("wifi") }
        guard tap("current camera network") else { return }
        shot("conectando", after: 1); shot("galeria", after: 9); tree("galeria")
        if tap("DSC04103") { shot("visor", after: 4); back() }
        if tap("Download") { shot("copiando", after: 1.5); tree("copiando"); _ = app.staticTexts["All files copied"].waitForExistence(timeout: 90); shot("copiado"); tap("Back") }
        shot("galeria-copiada", after: 2)
        if tap("Calendar") { shot("calendario", after: 2); tree("calendario"); back() }
    }

    func testEditar() {
        app.launch(); Thread.sleep(forTimeInterval: 4)
        if tap("Edit") { shot("editar", after: 4); tree("editar") }
        if tap("Double exposure") { shot("doble", after: 3); tree("doble") }
        back()
        guard tap("LUTs") else { return }
        shot("luts", after: 3); tree("luts")
        guard tap("Choose") else { return }
        Thread.sleep(forTimeInterval: 5); shot("selector"); tree("selector")
        let clip = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH[c] 'video'")).firstMatch
        if clip.waitForExistence(timeout: 8) { clip.tap(); shot("revelado", after: 12); tree("revelado") }
    }

    func testDisparar() {
        app.launch(); Thread.sleep(forTimeInterval: 4)
        if tap("Shoot") { shot("disparar", after: 2); tree("disparar") }
        if tap("Over Wi-Fi") { Thread.sleep(forTimeInterval: 1) }
        if tap("current camera network", wait: 5) { shot("directo", after: 10); tree("directo") }
    }
}

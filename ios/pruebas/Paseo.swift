import XCTest

/// Recorre la app como lo haría una persona, con la cámara simulada al otro lado, y deja una captura de cada paso.
final class Paseo: XCTestCase {
    private let app = XCUIApplication()
    private let out = ProcessInfo.processInfo.environment["CAPTURAS"] ?? "/tmp/capturas"
    private var n = 0

    override func setUp() {
        continueAfterFailure = true
        try? FileManager.default.createDirectory(atPath: out, withIntermediateDirectories: true)
        app.launchEnvironment["ALPHA_CAMERA"] = "127.0.0.1"
    }

    private func shot(_ name: String, after s: TimeInterval = 1.2) {
        Thread.sleep(forTimeInterval: s); n += 1
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: String(format: "%@/%02d-%@.png", out, n, name)))
    }

    @discardableResult
    private func tap(_ text: String, wait: TimeInterval = 8) -> Bool {
        let e = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", text)).firstMatch
        guard e.waitForExistence(timeout: wait) else {
            XCTFail("no está «\(text)»"); try? app.debugDescription.write(toFile: "\(out)/falta-\(n)-\(text.prefix(12)).txt", atomically: true, encoding: .utf8); return false
        }
        e.tap(); return true
    }

    func testPaseo() {
        app.launch()
        shot("inicio", after: 7)
        try? app.debugDescription.write(toFile: "\(out)/arbol-inicio.txt", atomically: true, encoding: .utf8)
        if tap("Settings") { shot("ajustes"); app.swipeUp(); shot("ajustes-2"); tap("Back") }
        if tap("Wi-Fi") { shot("wifi", after: 3); try? app.debugDescription.write(toFile: "\(out)/arbol-wifi.txt", atomically: true, encoding: .utf8) }
        if tap("current camera network") { shot("conectando", after: 1); shot("galeria", after: 8); try? app.debugDescription.write(toFile: "\(out)/arbol-galeria.txt", atomically: true, encoding: .utf8) }
    }
}

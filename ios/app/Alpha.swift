import AlphaKit
import SwiftUI

/// Todo está en Kotlin, compartido con Android. Aquí solo se abre la ventana.
@main
struct Main: App {
    @UIApplicationDelegateAdaptor(Turning.self) private var turning
    init() { Alpha.shared.start(models: Onnx()) }
    var body: some Scene { WindowGroup { Stage().ignoresSafeArea() } }
}

private struct Stage: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { Alpha.shared.screen() }
    func updateUIViewController(_ c: UIViewController, context: Context) {}
}

/// Hacia dónde se puede girar ahora mismo.
private final class Turning: NSObject, UIApplicationDelegate {
    func application(_ a: UIApplication, supportedInterfaceOrientationsFor w: UIWindow?) -> UIInterfaceOrientationMask { Alpha.shared.turns ? .allButUpsideDown : .portrait }
}

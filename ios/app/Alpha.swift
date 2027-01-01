import AlphaKit
import SwiftUI

/// Todo está en Kotlin, compartido con Android. Aquí solo se abre la ventana.
@main
struct Alpha: App {
    init() { MainKt.start(brain: nil) }
    var body: some Scene { WindowGroup { Stage().ignoresSafeArea() } }
}

private struct Stage: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { MainKt.screen() }
    func updateUIViewController(_ c: UIViewController, context: Context) {}
}

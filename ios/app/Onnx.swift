import AlphaKit
import Foundation

/// Abre los modelos de la app y los ejecuta en el propio iPhone.
final class Onnx: NSObject, Models {
    func open(path: String, threads: Int32) -> (any Session)? { thought_open(path, threads).map(Open.init) }

    private final class Open: NSObject, Session {
        private let t: OpaquePointer
        init(_ t: OpaquePointer) { self.t = t }
        deinit { thought_close(t) }
        private func names(_ k: Int32) -> [String] { (0..<thought_count(t, k)).map { String(cString: thought_name(t, k, $0)) } }
        var inputs: [String] { names(0) }
        var outputs: [String] { names(1) }
        func run(input: String, data: NSMutableData, shape: [KotlinLong], output: String) -> Data? {
            var n = 0; let s = shape.map { $0.int64Value }
            guard let r = thought_run(t, input, data.mutableBytes.assumingMemoryBound(to: Float.self), data.length / 4, s, s.count, output, &n) else { return nil }
            return Data(bytesNoCopy: r, count: n * 4, deallocator: .free)
        }
    }
}

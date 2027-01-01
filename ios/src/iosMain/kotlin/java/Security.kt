package java.security

import kotlinx.cinterop.*
import platform.CoreCrypto.*

class SecureRandom { fun nextBytes(b: ByteArray) { if (b.isNotEmpty()) b.usePinned { platform.Security.SecRandomCopyBytes(platform.Security.kSecRandomDefault, b.size.toULong(), it.addressOf(0)) } }; fun nextInt(n: Int): Int { val b = ByteArray(4); nextBytes(b); return ((b[0].toInt() and 127 shl 24) or (b[1].toInt() and 255 shl 16) or (b[2].toInt() and 255 shl 8) or (b[3].toInt() and 255)) % n } }

/** SHA-256, SHA-1 y MD5, a trozos. */
class MessageDigest private constructor(private val kind: Int) {
    private val a = Arena(); private val s = a.alloc<CC_SHA256_CTX>(); private val o = a.alloc<CC_SHA1_CTX>(); private val m = a.alloc<CC_MD5_CTX>()
    init { reset() }
    fun reset() { when (kind) { 0 -> CC_SHA256_Init(s.ptr); 1 -> CC_SHA1_Init(o.ptr); else -> CC_MD5_Init(m.ptr) } }
    fun update(b: ByteArray) = update(b, 0, b.size)
    fun update(b: ByteArray, off: Int, n: Int) { if (n > 0) b.usePinned { val p = it.addressOf(off); val k = n.toUInt(); when (kind) { 0 -> CC_SHA256_Update(s.ptr, p, k); 1 -> CC_SHA1_Update(o.ptr, p, k); else -> CC_MD5_Update(m.ptr, p, k) } } }
    fun digest(): ByteArray { val r = UByteArray(intArrayOf(32, 20, 16)[kind]); r.usePinned { val p = it.addressOf(0); when (kind) { 0 -> CC_SHA256_Final(p, s.ptr); 1 -> CC_SHA1_Final(p, o.ptr); else -> CC_MD5_Final(p, m.ptr) } }; reset(); return r.toByteArray() }
    fun digest(b: ByteArray): ByteArray { update(b); return digest() }
    companion object { fun getInstance(n: String) = MessageDigest(listOf("SHA-256", "SHA-1", "MD5").indexOf(n.uppercase()).also { require(it >= 0) { n } }) }
}

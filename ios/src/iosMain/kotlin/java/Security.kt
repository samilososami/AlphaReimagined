package java.security

import kotlinx.cinterop.*
import platform.CoreCrypto.*

class SecureRandom { fun nextBytes(b: ByteArray) { if (b.isNotEmpty()) b.usePinned { platform.Security.SecRandomCopyBytes(platform.Security.kSecRandomDefault, b.size.toULong(), it.addressOf(0)) } }; fun nextInt(n: Int): Int { val b = ByteArray(4); nextBytes(b); return ((b[0].toInt() and 127 shl 24) or (b[1].toInt() and 255 shl 16) or (b[2].toInt() and 255 shl 8) or (b[3].toInt() and 255)) % n } }

/** SHA-256 y MD5, a trozos. */
class MessageDigest private constructor(private val md5: Boolean) {
    private val a = Arena(); private val s = a.alloc<CC_SHA256_CTX>(); private val m = a.alloc<CC_MD5_CTX>()
    init { reset() }
    fun reset() { if (md5) CC_MD5_Init(m.ptr) else CC_SHA256_Init(s.ptr) }
    fun update(b: ByteArray) = update(b, 0, b.size)
    fun update(b: ByteArray, o: Int, n: Int) { if (n > 0) b.usePinned { if (md5) CC_MD5_Update(m.ptr, it.addressOf(o), n.toUInt()) else CC_SHA256_Update(s.ptr, it.addressOf(o), n.toUInt()) } }
    fun digest(): ByteArray { val o = UByteArray(if (md5) 16 else 32); o.usePinned { if (md5) CC_MD5_Final(it.addressOf(0), m.ptr) else CC_SHA256_Final(it.addressOf(0), s.ptr) }; reset(); return o.toByteArray() }
    fun digest(b: ByteArray): ByteArray { update(b); return digest() }
    companion object { fun getInstance(n: String) = MessageDigest(n.equals("MD5", true)) }
}

@file:OptIn(ExperimentalForeignApi::class)

package app.thraize.yume.core.crypto

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCBlockSizeAES128
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCSuccess
import platform.posix.size_tVar

actual fun aes128CbcDecrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
    require(key.size == 16 && iv.size == 16) { "AES-128 needs a 16-byte key and IV" }
    if (data.isEmpty()) return data
    val out = ByteArray(data.size + kCCBlockSizeAES128.toInt())
    return memScoped {
        val moved = alloc<size_tVar>()
        val status = key.usePinned { k ->
            iv.usePinned { i ->
                data.usePinned { d ->
                    out.usePinned { o ->
                        CCCrypt(
                            kCCDecrypt, kCCAlgorithmAES, kCCOptionPKCS7Padding,
                            k.addressOf(0), key.size.convert(),
                            i.addressOf(0),
                            d.addressOf(0), data.size.convert(),
                            o.addressOf(0), out.size.convert(),
                            moved.ptr,
                        )
                    }
                }
            }
        }
        check(status == kCCSuccess) { "AES decryption failed ($status)" }
        out.copyOf(moved.value.toInt())
    }
}

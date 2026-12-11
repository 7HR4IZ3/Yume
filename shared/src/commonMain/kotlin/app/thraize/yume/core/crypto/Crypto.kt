package app.thraize.yume.core.crypto

/** AES-128-CBC decryption with PKCS#7 padding, as HLS `METHOD=AES-128` specifies. Native on each platform. */
expect fun aes128CbcDecrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray

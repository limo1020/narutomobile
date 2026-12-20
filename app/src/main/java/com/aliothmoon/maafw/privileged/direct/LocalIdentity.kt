package com.aliothmoon.maafw.privileged.direct

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

// Wire representation adapted from RikkaApps/Shizuku 13.6.0 (Apache-2.0).
internal fun encodeIdentity(publicKey: RSAPublicKey): ByteArray {
    val n = publicKey.modulus
    require(n.bitLength() == 2048 && publicKey.publicExponent == BigInteger.valueOf(65537))
    val radix = BigInteger.ONE.shiftLeft(32)
    val buffer = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
    buffer.putInt(64).putInt(-n.mod(radix).modInverse(radix).toInt())
    for (value in listOf(n, BigInteger.ONE.shiftLeft(4096).mod(n))) {
        repeat(64) { buffer.putInt(value.shiftRight(it * 32).toInt()) }
    }
    buffer.putInt(publicKey.publicExponent.toInt())
    val label = Base64.getEncoder().encodeToString(buffer.array()) + " MAN@localhost\u0000"
    return ByteArray(8192).apply { label.toByteArray().copyInto(this, 1) }
}

/** Only this app's non-exportable key. Never imports the user's PC or Shizuku credentials. */
internal class LocalIdentity private constructor(
    private val privateKey: PrivateKey, private val certificate: X509Certificate, private val aliasName: String,
) : X509ExtendedKeyManager() {
    companion object {
        private const val STORE = "AndroidKeyStore"
        private const val LEGACY = "man.direct.local.v1"
        private const val CURRENT = "man.direct.local.v2"
        private fun store() = KeyStore.getInstance(STORE).apply { load(null) }
        fun forget() {
            val store = store()
            store.deleteEntry(LEGACY)
            store.deleteEntry(CURRENT)
        }
        fun load(create: Boolean, legacy: Boolean = false): LocalIdentity {
            val alias = if (legacy && !create) LEGACY else CURRENT
            val store = store()
            if (!store.containsAlias(alias)) {
                check(create)
                val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setCertificateSubject(X500Principal("CN=MAN"))
                    .setKeySize(2048)
                    // Conscrypt prepares the PSS-encoded TLS digest itself. Android Keystore must
                    // allow the resulting signature operation. No key export or decryption purpose.
                    .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256,
                        KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                    .build()
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, STORE).run {
                    initialize(spec)
                    generateKeyPair()
                }
            }
            return LocalIdentity(store.getKey(alias, null) as PrivateKey, store.getCertificate(alias) as X509Certificate, alias)
        }
    }

    val publicInfo get() = encodeIdentity(certificate.publicKey as RSAPublicKey)

    override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = aliasName
    override fun chooseEngineClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, engine: javax.net.ssl.SSLEngine?) = aliasName
    override fun getClientAliases(type: String?, issuers: Array<out Principal>?) = arrayOf(aliasName)
    override fun getCertificateChain(alias: String?) = arrayOf(certificate)
    override fun getPrivateKey(alias: String?) = privateKey
    override fun getServerAliases(type: String?, issuers: Array<out Principal>?): Array<String>? = null
    override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null

    fun secure(socket: Socket): SSLSocket {
        // adbd presents an ephemeral self-signed certificate. Scope this TLS context strictly to
        // a verified local endpoint. The user-entered pairing code authenticates the exchange.
        require(socket.isLocalPeer())
        val localPeer = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<out X509Certificate>, type: String) =
                throw CertificateException("Client only")
            override fun checkServerTrusted(chain: Array<out X509Certificate>, type: String) {
                if (chain.isEmpty() || !socket.isLocalPeer()) throw CertificateException()
                chain.first().verify(chain.first().publicKey)
            }
        }
        val context = SSLContext.getInstance("TLSv1.3")
        context.init(arrayOf(this), arrayOf(localPeer), null)
        val ssl = context.socketFactory.createSocket(socket, socket.inetAddress.hostAddress, socket.port, true) as SSLSocket
        ssl.enabledProtocols = arrayOf("TLSv1.3")
        ssl.soTimeout = 6000
        ssl.startHandshake()
        return ssl
    }
}

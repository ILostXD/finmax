package com.finmax.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.EOFException
import java.math.BigInteger
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509ExtendedTrustManager
import javax.security.auth.x500.X500Principal

/** A TV on this network, whether or not finmax runs on it. */
data class NearbyTv(val name: String, val host: String)

/** A TV this phone may wake. [key] is the TV's own key from the pairing: nothing else at that address gets a command. */
data class PairedTv(val name: String, val host: String, val key: String)

/**
 * Wakes a TV and opens finmax on it, the way Google's TV remote does: over the home network, after pairing once
 * with a code the TV shows. The messages are [TvRemote]'s. The phone's key never leaves the Android Keystore.
 */
class TvPower(context: Context) {
    private val prefs = context.getSharedPreferences("finmax_tvs", Context.MODE_PRIVATE)
    private val nsd by lazy { context.getSystemService(Context.NSD_SERVICE) as NsdManager }

    var paired by mutableStateOf(load())
        internal set

    private fun load(): List<PairedTv> = runCatching {
        val a = JSONArray(prefs.getString("tvs", "[]"))
        List(a.length()) { i -> a.getJSONObject(i).run { PairedTv(getString("name"), getString("host"), getString("key")) } }
    }.getOrDefault(emptyList())

    private fun save(tvs: List<PairedTv>) {
        paired = tvs
        prefs.edit().putString("tvs", JSONArray(tvs.map { JSONObject().put("name", it.name).put("host", it.host).put("key", it.key) }).toString()).apply()
    }

    fun forget(tv: PairedTv) = save(paired.filter { it.key != tv.key })

    /** TVs that answer on this network, growing as they are found. */
    fun nearby(): Flow<List<NearbyTv>> = callbackFlow {
        val found = LinkedHashMap<String, NearbyTv>()
        val waiting = ArrayDeque<NsdServiceInfo>()
        var busy = false
        // Android looks up one address at a time.
        fun next() {
            val info = synchronized(waiting) { if (busy) return; waiting.removeFirstOrNull()?.also { busy = true } } ?: return
            @Suppress("DEPRECATION")
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                fun over() { synchronized(waiting) { busy = false }; next() }
                override fun onResolveFailed(i: NsdServiceInfo, error: Int) = over()
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val all = if (Build.VERSION.SDK_INT >= 34) i.hostAddresses else listOfNotNull(i.host)
                    all.firstOrNull { it is Inet4Address }?.hostAddress?.let { host ->
                        val list = synchronized(found) { found[i.serviceName] = NearbyTv(i.serviceName, host); found.values.toList() }
                        trySend(list)
                    }
                    over()
                }
            })
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(i: NsdServiceInfo) { synchronized(waiting) { waiting += i }; next() }
            override fun onServiceLost(i: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) { close() }
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
        }
        nsd.discoverServices(TvRemote.SERVICE, NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    // ---- Pairing ------------------------------------------------------------------------------

    /** The TV shows a code while this is open. */
    inner class Pairing internal constructor(private val tv: NearbyTv, private val line: Line) {
        /** Null when it worked, otherwise what went wrong. The TV drops the pairing after a wrong code. */
        suspend fun enter(code: String): String? = withContext(Dispatchers.IO) {
            val secret = TvRemote.pairingSecret(code, rsa(certificate), rsa(line.tvCertificate)) { sha256(it) } ?: return@withContext "That isn't the code on the TV."
            val done = runCatching { line.send(TvRemote.pairingProof(secret)); TvRemote.pairingAnswer(line.read()) }.getOrNull()
            close()
            if (done != TvRemote.Pairing.Done) return@withContext "The TV didn't accept the code. Try again."
            val new = PairedTv(tv.name, tv.host, keyOf(line.tvCertificate))
            withContext(Dispatchers.Main) { save(paired.filter { it.key != new.key && it.name != new.name } + new) }
            null
        }

        fun close() { runCatching { line.socket.close() } }
    }

    /** Asks [tv] to show a code; null when it doesn't answer. */
    suspend fun pair(tv: NearbyTv): Pairing? = withContext(Dispatchers.IO) {
        var line: Line? = null
        runCatching {
            val l = Line(tv.host, TvRemote.PAIRING_PORT).also { line = it }
            l.send(TvRemote.pairingHello(Build.MODEL))
            while (true) when (val a = TvRemote.pairingAnswer(l.read())) {
                is TvRemote.Pairing.Reply -> l.send(a.bytes)
                TvRemote.Pairing.AskCode -> break
                else -> error("refused")
            }
            l.socket.soTimeout = 15_000
            Pairing(tv, l)
        }.onFailure { runCatching { line?.socket?.close() } }.getOrNull()
    }

    // ---- Waking -------------------------------------------------------------------------------

    /** Whether the last [wake] got through: tells "no answer" from "finmax didn't show up". */
    var reached = true
        private set

    /** Turns [tv] on and opens finmax there; false when it can't be reached. */
    suspend fun wake(tv: PairedTv): Boolean = tryWake(tv).also { reached = it }

    private suspend fun tryWake(tv: PairedTv): Boolean {
        if (withContext(Dispatchers.IO) { runCatching { open(tv) }.isSuccess }) return true
        // Routers hand out new addresses.
        val now = withTimeoutOrNull(6_000) { nearby().mapNotNull { all -> all.firstOrNull { it.name == tv.name && it.host != tv.host } }.first() } ?: return false
        val moved = tv.copy(host = now.host)
        if (!withContext(Dispatchers.IO) { runCatching { open(moved) }.isSuccess }) return false
        save(paired.map { if (it.key == tv.key) moved else it })
        return true
    }

    private fun open(tv: PairedTv) = Line(tv.host, TvRemote.PORT).run {
        socket.use {
            check(keyOf(tvCertificate) == tv.key) { "another device" }
            var on = false
            fun hear(m: ByteArray) {
                TvRemote.answer(m)?.let { send(it) }
                if (TvRemote.isReady(m)) on = TvRemote.isOn(m)
            }
            fun listenFor(ms: Long, untilOn: Boolean = false) {
                val end = System.nanoTime() + ms * 1_000_000
                while (true) {
                    val left = (end - System.nanoTime()) / 1_000_000
                    if (left <= 0 || untilOn && on) return
                    socket.soTimeout = left.toInt().coerceAtLeast(1)
                    val m = try { read() } catch (e: java.net.SocketTimeoutException) { return }
                    hear(m)
                }
            }
            while (true) { val m = read(); hear(m); if (TvRemote.isReady(m)) break }
            // The TV plugs in a pretend keyboard for each connection and loses keys sent before it is there.
            listenFor(700)
            // Home turns the screen itself on and switches it to this input (HDMI-CEC), but a sleeping box uses
            // up the first press to wake. It has no Wake key: the Chromecast's service doesn't know that one.
            if (!on) {
                for (press in 1..4) { send(TvRemote.key(TvRemote.HOME)); listenFor(1_500, untilOn = true); if (on) break }
                listenFor(1_500)
            }
            send(TvRemote.key(TvRemote.HOME))
            listenFor(1_000)
            // Twice: a home screen of the user's own can push itself back in front just after the first one.
            repeat(2) { send(TvRemote.open(LINK)); listenFor(2_000) }
        }
    }

    // ---- The encrypted line ---------------------------------------------------------------------

    internal inner class Line(host: String, port: Int) {
        val socket: SSLSocket = run {
            val plain = Socket()
            try {
                plain.connect(InetSocketAddress(host, port), 4_000)
                (tls.socketFactory.createSocket(plain, host, port, true) as SSLSocket).apply { soTimeout = 10_000; startHandshake() }
            } catch (e: Throwable) { plain.close(); throw e }
        }
        val tvCertificate = socket.session.peerCertificates.first() as X509Certificate
        private val input = DataInputStream(socket.inputStream.buffered())

        fun send(message: ByteArray) { socket.outputStream.write(TvRemote.frame(message)); socket.outputStream.flush() }

        fun read(): ByteArray {
            var size = 0
            var shift = 0
            while (true) {
                val b = input.read()
                if (b < 0) throw EOFException()
                size = size or ((b and 0x7f) shl shift)
                if (b and 0x80 == 0) break
                shift += 7
                check(shift < 28)
            }
            check(size in 0..1_000_000)
            return ByteArray(size).also { input.readFully(it) }
        }
    }

    private val keys by lazy {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(ALIAS)) KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
            initialize(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(2048)
                    .setCertificateSubject(X500Principal("CN=finmax"))
                    .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE) // how Android signs for TLS 1.3
                    .build(),
            )
        }.generateKeyPair()
        ks
    }
    private val certificate get() = keys.getCertificate(ALIAS) as X509Certificate

    private val tls by lazy {
        SSLContext.getInstance("TLS").apply {
            init(
                arrayOf(object : X509ExtendedKeyManager() {
                    override fun chooseClientAlias(types: Array<String>?, issuers: Array<Principal>?, s: Socket?) = ALIAS
                    override fun chooseEngineClientAlias(types: Array<String>?, issuers: Array<Principal>?, e: SSLEngine?) = ALIAS
                    override fun getClientAliases(type: String?, issuers: Array<Principal>?) = arrayOf(ALIAS)
                    override fun getServerAliases(type: String?, issuers: Array<Principal>?): Array<String>? = null
                    override fun chooseServerAlias(type: String?, issuers: Array<Principal>?, s: Socket?): String? = null
                    override fun getCertificateChain(alias: String?) = arrayOf(certificate)
                    override fun getPrivateKey(alias: String?) = keys.getKey(ALIAS, null) as PrivateKey
                }),
                arrayOf(OwnCertificates), null,
            )
        }
    }

    /** TVs sign their own certificates. The code proves the right one while pairing, and [open] checks for the same key after that. */
    private object OwnCertificates : X509ExtendedTrustManager() {
        override fun checkServerTrusted(chain: Array<X509Certificate>, type: String?) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, type: String?, s: Socket?) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, type: String?, e: SSLEngine?) = Unit
        override fun checkClientTrusted(chain: Array<X509Certificate>, type: String?) = Unit
        override fun checkClientTrusted(chain: Array<X509Certificate>, type: String?, s: Socket?) = Unit
        override fun checkClientTrusted(chain: Array<X509Certificate>, type: String?, e: SSLEngine?) = Unit
        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    }

    private fun rsa(c: X509Certificate) = (c.publicKey as RSAPublicKey).let { TvRemote.RsaKey(it.modulus.bytes(), it.publicExponent.bytes()) }
    private fun BigInteger.bytes() = toByteArray()
    private fun keyOf(c: X509Certificate) = Base64.encodeToString(sha256(c.publicKey.encoded), Base64.NO_WRAP)
    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)

    private companion object {
        const val ALIAS = "finmax_tv_remote"
        /** Opens finmax; see the manifest. */
        const val LINK = "finmax://open"
    }
}

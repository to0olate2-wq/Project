package app.falak.player.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import app.falak.player.data.SyncBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.ArrayDeque

/** Another device running The Player that is sharing right now. */
data class FoundDevice(val name: String, val address: String)

private const val SERVICE_TYPE = "_theplayer._tcp."

/** A friendly name for this device: the name set in Android, else its model. */
fun deviceName(context: Context): String {
    val set = try {
        android.provider.Settings.Global.getString(context.contentResolver, "device_name")
    } catch (e: Exception) {
        null
    }
    return set?.takeIf { it.isNotBlank() } ?: Build.MODEL.orEmpty().ifBlank { "Android device" }
}

/** Announces this device on the home network while sharing, so other devices list it by name. */
class Announcer(context: Context, private val serviceType: String = SERVICE_TYPE) {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var listener: NsdManager.RegistrationListener? = null

    fun start(name: String, port: Int) {
        val manager = nsd ?: return
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = this@Announcer.serviceType
            setPort(port)
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
        }
        try {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, l)
            listener = l
        } catch (e: Exception) {
            // discovery is a convenience: the address and code still work
        }
    }

    fun stop() {
        val l = listener ?: return
        listener = null
        try {
            nsd?.unregisterService(l)
        } catch (e: Exception) {
            // already gone
        }
    }
}

/** Lists devices that are sharing on the home network. Callbacks arrive on the main thread. */
class DeviceFinder(
    context: Context,
    private val serviceType: String = SERVICE_TYPE,
    /** (11.3) The port this device shares on now (0: it doesn't), to leave itself out by its address. */
    private val ownPort: () -> Int = { 0 },
    private val onChange: (List<FoundDevice>) -> Unit,
) {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val main = Handler(Looper.getMainLooper())
    private val found = LinkedHashMap<String, FoundDevice>()
    private val toResolve = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    /** (11.3) How often each device's address was asked for in vain. */
    private val tries = HashMap<String, Int>()
    private var listener: NsdManager.DiscoveryListener? = null
    private var ownName: String? = null

    /** [skipName]: this device's own name, only where every device's is different ([ownPort] otherwise). */
    fun start(skipName: String?) {
        val manager = nsd ?: return
        ownName = skipName
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post {
                    if (info.serviceName == ownName) return@post
                    toResolve.add(info)
                    resolveNext()
                }
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                main.post {
                    toResolve.removeAll { it.serviceName == info.serviceName }
                    tries.remove(info.serviceName)
                    if (found.remove(info.serviceName) != null) onChange(found.values.toList())
                }
            }
        }
        try {
            manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, l)
            listener = l
        } catch (e: Exception) {
            // no discovery on this device: the address can still be typed in
        }
    }

    private fun isThisDevice(host: InetAddress?, port: Int): Boolean =
        host != null && port > 0 && port == ownPort() && runCatching { NetworkInterface.getByInetAddress(host) != null }.getOrDefault(false)

    /** (11.3) One lost answer on a weak Wi-Fi: asked again in 2 s, up to 3 times (before, the device stayed unseen). */
    private fun askAgain(info: NsdServiceInfo) {
        val name = info.serviceName.orEmpty()
        val n = (tries[name] ?: 0) + 1
        if (n > 3) return
        tries[name] = n
        main.postDelayed({
            // (Not one that has gone meanwhile, or was found.)
            if (listener != null && name in tries && name !in found) {
                toResolve.add(info)
                resolveNext()
            }
        }, 2_000)
    }

    /** Older Android versions resolve one service at a time. */
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val manager = nsd ?: return
        if (resolving) return
        val next = toResolve.poll() ?: return
        resolving = true
        try {
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    main.post {
                        resolving = false
                        askAgain(next)
                        resolveNext()
                    }
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    main.post {
                        resolving = false
                        tries.remove(info.serviceName)
                        val host = info.host?.hostAddress
                        if (host != null && listener != null && !isThisDevice(info.host, info.port)) {
                            val address = if (host.contains(':')) "[$host]:${info.port}" else "$host:${info.port}"
                            found[info.serviceName] = FoundDevice(info.serviceName, address)
                            onChange(found.values.toList())
                        }
                        resolveNext()
                    }
                }
            })
        } catch (e: Exception) {
            resolving = false
            askAgain(next)
            resolveNext()
        }
    }

    fun stop() {
        val l = listener ?: return
        listener = null
        try {
            nsd?.stopServiceDiscovery(l)
        } catch (e: Exception) {
            // already stopped
        }
    }
}

/**
 * Talks to another device's sharing page: copy its playlists here, send ours there, or link. Since 9.0 every
 * step is sealed with a key both devices work out from the code ([Pairing]); the code itself never travels.
 */
object SyncClient {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun base(address: String): String {
        val a = address.trim().removePrefix("http://").removeSuffix("/")
        return "http://" + if (a.contains(':') && !a.endsWith("]")) a else "$a:${SyncServer.PORT}"
    }

    /** One sealed session with the device at [address] (good for a few minutes). */
    class Connection internal constructor(
        private val http: OkHttpClient,
        private val base: String,
        private val session: String,
        private val keys: Pairing.Keys,
    ) {
        private var n = 0L

        internal fun call(op: String, fill: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}): JsonObject {
            n++
            val ask = kotlinx.serialization.json.buildJsonObject {
                put("op", JsonPrimitive(op))
                if (n == 1L) put("proof", JsonPrimitive(Pairing.clientProof(keys)))
                fill()
            }.toString().toByteArray()
            val body = keys.seal(ask, Pairing.requestLabel(session, n)).toRequestBody("application/octet-stream".toMediaType())
            val req = Request.Builder().url("$base/api/sealed").header("X-Session", session).header("X-N", n.toString()).post(body).build()
            http.newCall(req).execute().use { res ->
                val bytes = res.body?.bytes() ?: ByteArray(0)
                if (!res.isSuccessful) throw IOException(errorOf(String(bytes)) ?: "The other device said no (${res.code})")
                val plain = try {
                    keys.open(bytes, Pairing.answerLabel(session, n))
                } catch (e: IOException) {
                    throw IOException("The answer was changed on the way. Try again on your home Wi-Fi.")
                }
                val o = Json.parseToJsonElement(String(plain)) as? JsonObject ?: throw IOException("Unexpected answer")
                (o["error"] as? JsonPrimitive)?.content?.let { throw IOException(it) }
                return o
            }
        }
    }

    /**
     * Opens a sealed session with [code]. Throws IOException with a plain reason: the wrong code, or a device with
     * The Player before 9.0 (which would only take the code and passwords in the open, so it's asked to update).
     */
    suspend fun connect(http: OkHttpClient, address: String, code: String): Connection = withContext(Dispatchers.IO) {
        val base = base(address)
        val info = http.newCall(Request.Builder().url("$base/api/info").build()).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IOException("The other device said no (${res.code})")
            Json.parseToJsonElement(text) as? JsonObject ?: throw IOException("Unexpected answer")
        }
        val name = (info["device"] as? JsonPrimitive)?.content?.ifBlank { null } ?: "The other device"
        val version = (info["pairing"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
        if (version < Pairing.VERSION) throw IOException(oldDevice(name))
        val start = Pairing.start(code)
        val payload = kotlinx.serialization.json.buildJsonObject { put("t", JsonPrimitive(start.message)) }.toString()
        val req = Request.Builder().url("$base/api/pair").post(payload.toRequestBody("application/json".toMediaType())).build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IOException(errorOf(text) ?: "The other device said no (${res.code})")
            val o = Json.parseToJsonElement(text) as? JsonObject ?: throw IOException("Unexpected answer")
            fun str(k: String) = (o[k] as? JsonPrimitive)?.content.orEmpty()
            val keys = try {
                start.finish(str("s"), str("proof"))
            } catch (e: IllegalArgumentException) {
                throw IOException("Unexpected answer")
            }
            Connection(http, base, str("session"), keys)
        }
    }

    /** What a device before 9.0 is told it needs. */
    fun oldDevice(name: String) = "$name has an older The Player. Update The Player there to 9.0 or later, then try again."

    suspend fun fetch(c: Connection): SyncBundle = withContext(Dispatchers.IO) {
        val text = (c.call("get")["bundle"] as? JsonPrimitive)?.content ?: throw IOException("Unexpected answer")
        json.decodeFromString(SyncBundle.serializer(), text)
    }

    suspend fun send(c: Connection, bundle: SyncBundle): String = withContext(Dispatchers.IO) {
        val text = json.encodeToString(SyncBundle.serializer(), bundle)
        (c.call("send") { put("bundle", JsonPrimitive(text)) }["message"] as? JsonPrimitive)?.content ?: "Sent"
    }

    /** Links this device with the one showing the code: returns its shared secret, id and name. */
    suspend fun link(c: Connection, myId: String, myName: String): Triple<String, String, String> = withContext(Dispatchers.IO) {
        val o = c.call("link") {
            put("deviceId", JsonPrimitive(myId))
            put("device", JsonPrimitive(myName))
        }
        fun str(k: String) = (o[k] as? JsonPrimitive)?.content.orEmpty()
        if (str("key").isEmpty()) throw IOException("Unexpected answer")
        Triple(str("key"), str("deviceId"), str("device"))
    }

    private fun errorOf(text: String): String? = try {
        ((Json.parseToJsonElement(text) as? JsonObject)?.get("error") as? JsonPrimitive)?.content
    } catch (e: Exception) {
        null
    }
}

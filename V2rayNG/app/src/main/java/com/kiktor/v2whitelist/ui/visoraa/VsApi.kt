package com.kiktor.v2whitelist.ui.visoraa

import android.os.Handler
import android.os.Looper
import com.kiktor.v2whitelist.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Visoraa VPN — the only place that talks to our backend.
 *
 * Everything is a blocking call meant to run on a worker thread; the screens wrap it with [background]
 * and get their answer back on the main thread with [ui]. No credential is stored here — the server
 * endpoint is fetched per device and imported into the app's own configuration store.
 */
object VsApi {

    const val BASE = "https://vpn.visoraa.com"
    const val SUBSCRIPTION_REQUIRED = 402

    class Answer(val code: Int, val raw: String) {
        val ok: Boolean get() = code in 200..299
        val offline: Boolean get() = code <= 0
        val subscriptionRequired: Boolean get() = code == SUBSCRIPTION_REQUIRED
        fun obj(): JSONObject? = try {
            JSONObject(raw)
        } catch (ignored: Exception) {
            null
        }

        fun arr(): org.json.JSONArray? = try {
            org.json.JSONArray(raw)
        } catch (ignored: Exception) {
            null
        }
    }

    fun post(path: String, body: JSONObject, timeoutMs: Int = 12000): Answer = try {
        val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "VisoraaVPN/" + BuildConfig.VERSION_NAME)
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        Answer(code, raw)
    } catch (ignored: Exception) {
        Answer(0, "")
    }

    fun background(work: () -> Unit) {
        Thread(work).start()
    }

    fun ui(work: () -> Unit) {
        Handler(Looper.getMainLooper()).post(work)
    }

    //region Endpoints

    /** Registers (or looks up) this device and returns its access token plus subscription state. */
    fun register(deviceId: String, model: String): Answer = post(
        "/api/v1/register",
        JSONObject().put("device_id", deviceId).put("platform", "android")
            .put("model", model).put("app_version", BuildConfig.VERSION_NAME)
    )

    /** Registers and returns the access token, or "" when the server did not hand one out. */
    fun tokenFor(deviceId: String, model: String): String =
        register(deviceId, model).obj()?.optString("token").orEmpty()

    fun me(token: String): Answer = post("/api/v1/me", JSONObject().put("token", token))

    /**
     * Redeems a friend code. The code is normalised before it is sent, so the server never has to guess
     * the case; the answer always carries ok/error (a wrong or spent code is not an HTTP error).
     */
    fun promo(token: String, code: String): Answer =
        post("/api/v1/promo", JSONObject().put("token", token).put("code", VsPromo.normalize(code)))

    /** The authorized server list of the signed-in device; 402 while no subscription is active. */
    fun servers(token: String): Answer = post("/api/v1/servers", JSONObject().put("token", token))

    /**
     * A short code the owner sends to the bot (`/start <code>`). It binds this device to his Telegram
     * account on the server, so a payment made in the bot lands on this phone and vice versa.
     */
    fun linkCode(token: String): Answer =
        post("/api/v1/link/code", JSONObject().put("token", token), 12000)

    /** The text a screen shows when a call failed (kept in [VsFailure] so it can be unit-tested). */
    fun describe(answer: Answer): String = VsFailure.summary(answer.code, answer.raw)

    fun order(token: String, planCode: String): Answer =
        post("/api/v1/order", JSONObject().put("token", token).put("plan", planCode))

    fun orderStatus(token: String, orderRef: String): Answer =
        post("/api/v1/order/status", JSONObject().put("token", token).put("order_ref", orderRef))

    fun version(): Answer = post("/api/v1/version", JSONObject())

    fun supportSend(token: String, text: String): Answer =
        post("/api/v1/support/send", JSONObject().put("token", token).put("text", text))

    fun supportList(token: String): Answer = post("/api/v1/support/list", JSONObject().put("token", token))

    fun event(deviceId: String, kind: String): Answer = post(
        "/api/v1/event",
        JSONObject().put("device_id", deviceId).put("kind", kind).put("platform", "android")
            .put("app_version", BuildConfig.VERSION_NAME)
    )
    //endregion
}

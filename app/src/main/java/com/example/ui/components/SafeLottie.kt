package com.example.ui.components

import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Defensive Lottie JSON repair and off-screen validation utilities.
 * Prevents PolystarContent NullPointerException (missing "is"/"os"/"ir"/"or")
 * and malformed JSON crashes during Compose DrawScope rendering.
 */
object LottieJsonSanitizer {
    private const val TAG = "SafeLottie"

    private val remoteLottieClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val remoteJsonCache = LruCache<String, String>(32)

    fun evictConnections() {
        try {
            remoteLottieClient.connectionPool.evictAll()
        } catch (_: Exception) {}
    }

    /**
     * Ensures every `"ty": "sr"` (Polystar) shape has valid non-null AnimatableFloatValue
     * properties required by Lottie Android (`PolystarContent.<init>`), specifically:
     * - `"or"` (outerRadius)
     * - `"os"` (outerRoundedness)
     * - `"ir"` (innerRadius) when `"sy": 1` (Star)
     * - `"is"` (innerRoundedness) when `"sy": 1` (Star)
     * - `"pt"` (points), `"p"` (position), `"r"` (rotation)
     */
    fun sanitizePolystarJson(rawJson: String): String {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) return rawJson
        return try {
            val root = JSONObject(trimmed)
            var mutated = false
            root.optJSONArray("layers")?.let { layers ->
                if (sanitizeLayerArray(layers)) mutated = true
            }
            root.optJSONArray("assets")?.let { assets ->
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    asset.optJSONArray("layers")?.let { layers ->
                        if (sanitizeLayerArray(layers)) mutated = true
                    }
                }
            }
            if (mutated) root.toString() else rawJson
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "Failed sanitizing Lottie JSON: ${e.message}") }
            rawJson
        }
    }

    private fun sanitizeLayerArray(layers: JSONArray): Boolean {
        var mutated = false
        for (i in 0 until layers.length()) {
            val layer = layers.optJSONObject(i) ?: continue
            layer.optJSONArray("shapes")?.let { shapes ->
                if (sanitizeShapeArray(shapes)) mutated = true
            }
        }
        return mutated
    }

    private fun sanitizeShapeArray(shapes: JSONArray): Boolean {
        var mutated = false
        for (i in 0 until shapes.length()) {
            val shape = shapes.optJSONObject(i) ?: continue
            val ty = shape.optString("ty", "")
            if (ty == "sr") {
                if (repairPolystarShape(shape)) mutated = true
            }
            shape.optJSONArray("it")?.let { nested ->
                if (sanitizeShapeArray(nested)) mutated = true
            }
        }
        return mutated
    }

    private fun repairPolystarShape(shape: JSONObject): Boolean {
        var mutated = false
        val starType = shape.optInt("sy", 1)
        if (!shape.has("sy") || (starType != 1 && starType != 2)) {
            shape.put("sy", 1)
            mutated = true
        }
        val effectiveType = shape.optInt("sy", 1)
        if (!shape.has("pt") || shape.isNull("pt")) {
            shape.put("pt", defaultAnimFloat(5))
            mutated = true
        }
        if (!shape.has("p") || shape.isNull("p")) {
            shape.put("p", JSONObject().apply {
                put("a", 0)
                put("k", JSONArray().apply { put(0); put(0) })
            })
            mutated = true
        }
        if (!shape.has("r") || shape.isNull("r")) {
            shape.put("r", defaultAnimFloat(0))
            mutated = true
        }
        if (!shape.has("or") || shape.isNull("or")) {
            shape.put("or", defaultAnimFloat(20))
            mutated = true
        }
        if (!shape.has("os") || shape.isNull("os")) {
            shape.put("os", defaultAnimFloat(0))
            mutated = true
        }
        if (effectiveType == 1) {
            if (!shape.has("ir") || shape.isNull("ir")) {
                shape.put("ir", defaultAnimFloat(10))
                mutated = true
            }
            if (!shape.has("is") || shape.isNull("is")) {
                shape.put("is", defaultAnimFloat(0))
                mutated = true
            }
        }
        return mutated
    }

    private fun defaultAnimFloat(value: Number): JSONObject {
        return JSONObject().apply {
            put("a", 0)
            put("k", value)
        }
    }

    fun validateCompositionDrawable(composition: LottieComposition): Boolean {
        return try {
            val testDrawable = LottieDrawable()
            testDrawable.composition = composition
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Lottie composition failed dry-run validation (${t.javaClass.simpleName}): ${t.message}")
            false
        }
    }

    suspend fun loadAndValidateFromJson(rawJson: String, cacheKey: String): LottieComposition? =
        withContext(Dispatchers.IO) {
            try {
                val sanitized = sanitizePolystarJson(rawJson)
                val result = LottieCompositionFactory.fromJsonStringSync(sanitized, "${cacheKey}_safe_v1")
                val ex = result.exception
                val comp = result.value
                if (ex != null || comp == null) {
                    Log.w(TAG, "Lottie local parse failed for $cacheKey: ${ex?.message}")
                    return@withContext null
                }
                if (!validateCompositionDrawable(comp)) {
                    return@withContext null
                }
                comp
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Lottie local load error for $cacheKey: ${t.message}")
                null
            }
        }

    suspend fun loadAndValidateFromUrl(url: String): LottieComposition? =
        withContext(Dispatchers.IO) {
            if (url.isBlank()) return@withContext null
            try {
                val rawJson = remoteJsonCache.get(url) ?: run {
                    val req = Request.Builder().url(url).get().build()
                    remoteLottieClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            Log.w(TAG, "Remote Lottie HTTP ${resp.code} for $url")
                            return@withContext null
                        }
                        val body = resp.body?.string()
                        if (body.isNullOrBlank()) return@withContext null
                        remoteJsonCache.put(url, body)
                        body
                    }
                }
                val sanitized = sanitizePolystarJson(rawJson)
                val cacheKey = "remote_safe_${url.hashCode()}"
                val result = LottieCompositionFactory.fromJsonStringSync(sanitized, cacheKey)
                val ex = result.exception
                val comp = result.value
                if (ex != null || comp == null) {
                    Log.w(TAG, "Remote Lottie parse failed for $url: ${ex?.message}")
                    return@withContext null
                }
                if (!validateCompositionDrawable(comp)) {
                    return@withContext null
                }
                comp
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Remote Lottie fetch/parse error for $url: ${t.message}")
                null
            }
        }
}

@Composable
fun rememberSafeLottieCompositionFromJson(
    rawJson: String,
    cacheKey: String
): LottieComposition? {
    var composition by remember(cacheKey, rawJson) { mutableStateOf<LottieComposition?>(null) }

    LaunchedEffect(cacheKey, rawJson) {
        try {
            composition = LottieJsonSanitizer.loadAndValidateFromJson(rawJson, cacheKey)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("SafeLottie", "SafeLottie JSON load error for $cacheKey: ${t.javaClass.simpleName}")
            composition = null
        }
    }

    return composition
}

@Composable
fun rememberSafeLottieCompositionFromUrl(
    url: String,
    onFailure: () -> Unit = {}
): LottieComposition? {
    var composition by remember(url) { mutableStateOf<LottieComposition?>(null) }

    LaunchedEffect(url) {
        try {
            val loaded = LottieJsonSanitizer.loadAndValidateFromUrl(url)
            composition = loaded
            if (loaded == null && url.isNotBlank()) {
                onFailure()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("SafeLottie", "SafeLottie URL load error for $url: ${t.javaClass.simpleName}")
            composition = null
            if (url.isNotBlank()) {
                onFailure()
            }
        }
    }

    return composition
}

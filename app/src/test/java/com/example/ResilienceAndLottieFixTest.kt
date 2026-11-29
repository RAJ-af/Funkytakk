package com.example

import android.content.Context
import android.content.ContextWrapper
import com.example.repository.DefaultStickerRepository
import com.example.repository.StickerLoadResult
import com.example.ui.chat.ChatAnimatedStickers
import com.example.ui.components.LottieJsonSanitizer
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import sun.misc.Unsafe
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ResilienceAndLottieFixTest {

    @Test
    fun getIdempotentRetryInterceptor_retriesGetTwiceThenSucceeds() {
        val attempts = AtomicInteger(0)
        val req = Request.Builder()
            .url("https://example.supabase.co/rest/v1/voice_rooms")
            .get()
            .build()

        val chain = FakeInterceptorChain(req) {
            val count = attempts.incrementAndGet()
            if (count <= 2) {
                throw SocketTimeoutException("Simulated timeout #$count")
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_2)
                .code(200)
                .message("OK")
                .body("[]".toResponseBody("application/json".toMediaType()))
                .build()
        }

        val response = SupabaseClient.getIdempotentRetryInterceptor.intercept(chain)
        assertEquals(200, response.code)
        assertEquals(3, attempts.get())
    }

    @Test
    fun getIdempotentRetryInterceptor_neverRetriesPostOrPatch() {
        for (method in listOf("POST", "PATCH")) {
            val attempts = AtomicInteger(0)
            val body = "{}".toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("https://example.supabase.co/rest/v1/rpc/create_voice_room")
                .method(method, body)
                .build()

            val chain = FakeInterceptorChain(req) {
                attempts.incrementAndGet()
                throw SocketTimeoutException("Timeout on $method")
            }

            try {
                SupabaseClient.getIdempotentRetryInterceptor.intercept(chain)
                fail("Expected SocketTimeoutException for $method")
            } catch (_: SocketTimeoutException) {
                // Expected
            }
            assertEquals("$method must only execute once", 1, attempts.get())
        }
    }

    @Test
    fun allChatAnimatedStickers_haveCompletePolystarProperties() {
        assertTrue(ChatAnimatedStickers.allStickers.isNotEmpty())
        ChatAnimatedStickers.allStickers.forEach { sticker ->
            val root = JSONObject(sticker.lottieJson)
            val layers = root.getJSONArray("layers")
            val polystars = mutableListOf<JSONObject>()
            collectPolystars(layers, polystars)
            assertTrue("Expected polystar shapes in ${sticker.id}", polystars.isNotEmpty())
            polystars.forEach { sr ->
                assertNotNull("Missing 'or' in ${sticker.id}", sr.optJSONObject("or"))
                assertNotNull("Missing 'os' in ${sticker.id}", sr.optJSONObject("os"))
                assertNotNull("Missing 'pt' in ${sticker.id}", sr.optJSONObject("pt"))
                assertNotNull("Missing 'p' in ${sticker.id}", sr.optJSONObject("p"))
                assertNotNull("Missing 'r' in ${sticker.id}", sr.optJSONObject("r"))
                if (sr.optInt("sy", 1) == 1) {
                    assertNotNull("Missing 'ir' in ${sticker.id}", sr.optJSONObject("ir"))
                    assertNotNull("Missing 'is' in ${sticker.id}", sr.optJSONObject("is"))
                }
            }
            // Verify idempotence: sanitizer must leave valid sticker payloads intact
            val sanitized = LottieJsonSanitizer.sanitizePolystarJson(sticker.lottieJson)
            assertEquals(sticker.lottieJson, sanitized)
        }
    }

    @Test
    fun sanitizePolystarJson_repairsMissingInnerAndOuterRoundednessForStarAndPolygon() {
        val brokenStarAndPolygonJson = """
            {
              "v":"5.7.4","fr":30,"ip":0,"op":60,"w":200,"h":200,
              "layers":[
                {
                  "ddd":0,"ind":1,"ty":4,"nm":"polystar_layer",
                  "shapes":[
                    {"ty":"gr","it":[
                      {"ty":"sr","sy":1,"pt":{"a":0,"k":5},"p":{"a":0,"k":[0,0]},"r":{"a":0,"k":0},"ir":{"a":0,"k":10},"or":{"a":0,"k":20}},
                      {"ty":"sr","sy":2,"pt":{"a":0,"k":6},"p":{"a":0,"k":[0,0]},"r":{"a":0,"k":0}}
                    ]}
                  ]
                }
              ]
            }
        """.trimIndent()

        val repaired = LottieJsonSanitizer.sanitizePolystarJson(brokenStarAndPolygonJson)
        val root = JSONObject(repaired)
        val polystars = mutableListOf<JSONObject>()
        collectPolystars(root.getJSONArray("layers"), polystars)

        assertEquals(2, polystars.size)
        val star = polystars[0]
        assertNotNull("Sanitizer must add missing 'is' for sy=1", star.optJSONObject("is"))
        assertNotNull("Sanitizer must add missing 'os' for sy=1", star.optJSONObject("os"))
        assertEquals(0, star.getJSONObject("is").getInt("k"))
        assertEquals(0, star.getJSONObject("os").getInt("k"))

        val polygon = polystars[1]
        assertNotNull("Sanitizer must add missing 'or' for sy=2", polygon.optJSONObject("or"))
        assertNotNull("Sanitizer must add missing 'os' for sy=2", polygon.optJSONObject("os"))

        val malformed = "{not valid json"
        assertEquals(malformed, LottieJsonSanitizer.sanitizePolystarJson(malformed))
    }

    @Test
    fun stickersFeatureFlag_isDisabledAndRepositoryReturnsDisabledWithoutNetwork() = runBlocking {
        assertFalse("Stickers must default to disabled", FeatureFlags.STICKERS_ENABLED)

        val repo = DefaultStickerRepository()
        assertFalse(repo.isEnabled())

        val dummyContext = allocateDummyContext()
        val catalog = repo.loadStickerCatalog(dummyContext)
        assertTrue(catalog is StickerLoadResult.Disabled)

        val storePacks = repo.getStoreStickerPacks(dummyContext)
        assertTrue(storePacks.isSuccess)
        assertTrue(storePacks.getOrNull().orEmpty().isEmpty())

        val ownedPacks = repo.getOwnedChatStickerPacks(dummyContext)
        assertTrue(ownedPacks.isSuccess)
        assertTrue(ownedPacks.getOrNull().orEmpty().isEmpty())
    }

    private fun allocateDummyContext(): Context {
        val unsafeField = Unsafe::class.java.getDeclaredField("theUnsafe")
        unsafeField.isAccessible = true
        val unsafe = unsafeField.get(null) as Unsafe
        return unsafe.allocateInstance(ContextWrapper::class.java) as Context
    }

    private fun collectPolystars(layers: JSONArray, out: MutableList<JSONObject>) {
        for (i in 0 until layers.length()) {
            val layer = layers.optJSONObject(i) ?: continue
            layer.optJSONArray("shapes")?.let { collectPolystarsFromShapes(it, out) }
        }
    }

    private fun collectPolystarsFromShapes(shapes: JSONArray, out: MutableList<JSONObject>) {
        for (i in 0 until shapes.length()) {
            val shape = shapes.optJSONObject(i) ?: continue
            if (shape.optString("ty") == "sr") {
                out.add(shape)
            }
            shape.optJSONArray("it")?.let { collectPolystarsFromShapes(it, out) }
        }
    }

    private class FakeInterceptorChain(
        private val req: Request,
        private val handler: (Request) -> Response
    ) : Interceptor.Chain {
        override fun request(): Request = req
        override fun proceed(request: Request): Response = handler(request)
        override fun connection(): Connection? = null
        override fun call(): Call = object : Call {
            override fun request(): Request = req
            override fun execute(): Response = handler(req)
            override fun enqueue(responseCallback: okhttp3.Callback) {}
            override fun cancel() {}
            override fun isExecuted(): Boolean = false
            override fun isCanceled(): Boolean = false
            override fun timeout(): okio.Timeout = okio.Timeout.NONE
            override fun clone(): Call = this
        }
        override fun connectTimeoutMillis(): Int = 10_000
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 15_000
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 15_000
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }
}

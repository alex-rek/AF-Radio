package com.radiowave.app

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.Response

internal object CatalogHttp {
    suspend fun get(url: String): String = request(url)

    suspend fun request(url: String, form: Map<String, String>? = null): String = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder().url(url).header("User-Agent", "AF-Radio/1.0")
        if (url.startsWith("https://top-radio.ru/")) {
            request.header("Referer", "https://top-radio.ru/").header("Origin", "https://top-radio.ru")
                .header("X-Requested-With", "XMLHttpRequest")
        }
        if (form != null) request.post(FormBody.Builder().apply { form.forEach { (key, value) -> add(key, value) } }.build())
        val call = RadioNetwork.client().newBuilder().connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS).callTimeout(7, TimeUnit.SECONDS).build().newCall(request.build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val text = response.use {
                        if (!it.isSuccessful) throw IOException("Catalog HTTP ${it.code}")
                        val body = it.body ?: throw IOException("Empty catalog response")
                        val maxBytes = if (request.build().url.host.endsWith(".api.radio-browser.info")) 16_000_000 else 4_000_000
                        val output = java.io.ByteArrayOutputStream()
                        body.byteStream().use { input ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (output.size() + count > maxBytes) throw IOException("Catalog response too large")
                                output.write(buffer, 0, count)
                            }
                        }
                        val bytes = output.toByteArray()
                        String(bytes, body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8)
                    }
                    if (continuation.isActive) continuation.resume(text)
                } catch (error: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
            }
        })
    }
}

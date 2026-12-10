package com.vortessence.weather.core.network

import android.content.Context
import com.vortessence.weather.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpStatusException(
    val code: Int,
    val url: String,
    message: String = "HTTP $code for $url",
) : IOException(message)

class NetworkClient(context: Context) {

    private val appContext: Context = context.applicationContext

    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
        isLenient = true
    }

    val userAgent: String =
        "VortessenceWeather/${BuildConfig.VERSION_NAME} (Android; FOSS; https://github.com/PcmciaKai/Vortessence-Weather)"

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = 64
                    maxRequestsPerHost = 12
                },
            )
            .cache(Cache(File(appContext.cacheDir, HTTP_CACHE_DIR), HTTP_CACHE_MAX_BYTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val original = chain.request()
                val builder = original.newBuilder()
                if (original.header("User-Agent") == null) {
                    builder.header("User-Agent", userAgent)
                }
                chain.proceed(builder.build())
            }
            .build()
    }

    suspend fun getString(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): String {
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
        for ((name, value) in headers) {
            requestBuilder.header(name, value)
        }
        val call = okHttpClient.newCall(requestBuilder.build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { res ->
                            if (!res.isSuccessful) {
                                if (continuation.isActive) {
                                    continuation.resumeWithException(HttpStatusException(res.code, url))
                                }
                                return
                            }
                            val body = res.body.string()
                            if (continuation.isActive) {
                                continuation.resume(body)
                            }
                        }
                    } catch (e: IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }
                }
            })
        }
    }

    suspend fun getBytes(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): ByteArray {
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", "image/png,image/*;q=0.8,*/*;q=0.5")
        for ((name, value) in headers) {
            requestBuilder.header(name, value)
        }
        val call = okHttpClient.newCall(requestBuilder.build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { res ->
                            if (!res.isSuccessful) {
                                if (continuation.isActive) {
                                    continuation.resumeWithException(HttpStatusException(res.code, url))
                                }
                                return
                            }
                            val bytes = res.body.bytes()
                            if (continuation.isActive) {
                                continuation.resume(bytes)
                            }
                        }
                    } catch (e: IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }
                }
            })
        }
    }

    companion object {
        private const val HTTP_CACHE_DIR = "http_cache"
        private const val HTTP_CACHE_MAX_BYTES = 20L * 1024L * 1024L
    }
}

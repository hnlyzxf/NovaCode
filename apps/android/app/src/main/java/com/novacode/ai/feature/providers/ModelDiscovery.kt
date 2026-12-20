package com.novacode.ai.feature.providers

import com.novacode.ai.i18n.tr
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

private val modelHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()

internal suspend fun discoverModelsViaAndroid(
    baseUrl: String,
    apiKey: String,
    protocol: String,
): List<JSONObject> = withContext(Dispatchers.IO) {
    val trimmedBase = baseUrl.trim().trimEnd('/')
    val parsed = trimmedBase.toHttpUrlOrNull()
        ?: throw IOException(tr("Base URL 格式无效", "Invalid base URL"))
    if (parsed.scheme != "http" && parsed.scheme != "https") {
        throw IOException(tr("Base URL 需以 http:// 或 https:// 开头", "Base URL must start with http:// or https://"))
    }
    val key = apiKey.trim()
    if (key.isEmpty()) {
        throw IOException(tr("请输入 API Key", "API key is required"))
    }
    val path = parsed.encodedPath.trimEnd('/')
    val primaryEndpoint = when (protocol) {
        "gemini" -> trimmedBase + if (path.endsWith("/v1") || path.endsWith("/v1beta")) "/models" else "/v1beta/models"
        "anthropic" -> trimmedBase + if (path.endsWith("/v1")) "/models" else "/v1/models"
        else -> trimmedBase + if (path.isEmpty()) "/v1/models" else "/models"
    }

    val candidates = buildList {
        add(primaryEndpoint)
        if (protocol == "openai" && !primaryEndpoint.endsWith("/v1/models")) {
            add("$trimmedBase/v1/models")
        }
    }

    var lastError: Exception? = null
    for (endpoint in candidates) {
        val urlBuilder = endpoint.toHttpUrlOrNull()?.newBuilder()
            ?: throw IOException(tr("模型接口地址无效", "Invalid model endpoint URL"))
        when (protocol) {
            "gemini" -> urlBuilder.addQueryParameter("pageSize", "1000")
            "anthropic" -> urlBuilder.addQueryParameter("limit", "1000")
        }
        val reqBuilder = Request.Builder()
            .url(urlBuilder.build())
            .header("Accept", "application/json")
            .header("User-Agent", "NovaCode/1.0")
        when (protocol) {
            "gemini" -> reqBuilder.header("x-goog-api-key", key)
            "anthropic" -> reqBuilder.header("x-api-key", key).header("anthropic-version", "2023-06-01")
            else -> reqBuilder.header("Authorization", "Bearer $key")
        }
        try {
            modelHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (response.code == 404 && endpoint != candidates.last()) {
                    return@use
                }
                if (!response.isSuccessful) {
                    throw IOException(tr("模型接口返回 HTTP ${response.code}", "Model request returned HTTP ${response.code}"))
                }
                val raw = response.body.string()
                val json = JSONObject(raw)
                val rows = json.optJSONArray(if (protocol == "gemini") "models" else "data")
                    ?: throw IOException(tr("响应中缺少模型列表字段", "Model response is missing its model list"))
                val out = LinkedHashMap<String, JSONObject>()
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i) ?: continue
                    var ident = row.optString(if (protocol == "gemini") "name" else "id").trim()
                    if (ident.isEmpty() || ident.length > 512) continue
                    if (protocol == "gemini") ident = ident.removePrefix("models/")
                    val name = row.optString("displayName")
                        .ifBlank { row.optString("display_name") }
                        .ifBlank { ident }
                    out[ident] = JSONObject().put("id", ident).put("name", name)
                }
                return@withContext out.values.sortedBy { it.optString("id") }
            }
        } catch (e: Exception) {
            lastError = e
            if (endpoint == candidates.last()) break
        }
    }
    throw lastError ?: IOException(tr("无法连接模型接口", "Unable to reach model endpoint"))
}

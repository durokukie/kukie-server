package com.duro.kukie.llmmodel.infrastructure

import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.global.util.logger
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.body
import java.net.http.HttpClient
import java.time.Duration

/** 직접 서빙하는 오픈소스 모델을 OpenAI 호환 Chat Completions 로 부른다. 답 모양은 vLLM structured outputs 로 강제한다. */
class OssChatClient internal constructor(
    private val restClient: RestClient,
    private val target: OssLlmTarget,
    private val properties: OssLlmProperties,
) {

    // 꺼진 Pod 는 접속에서 바로 걸러야 원래 모델로 넘어갈 시간이 남는다
    constructor(restClientBuilder: RestClient.Builder, target: OssLlmTarget, properties: OssLlmProperties, readTimeout: Duration) : this(
        restClientBuilder
            .requestFactory(JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build()).apply { setReadTimeout(readTimeout) })
            .build(),
        target,
        properties,
    )

    private val log = logger()

    val enabled: Boolean
        get() = target.current() != null

    /** JSON 답 본문. 꺼져 있거나 부르지 못했거나 끊긴 답이면 null. */
    fun complete(request: Request): String? {
        val (baseUrl, model) = target.current() ?: return null
        val response = try {
            restClient.post()
                .uri(baseUrl.trimEnd('/') + "/chat/completions")
                .headers { if (properties.apiKey.isNotBlank()) it.setBearerAuth(properties.apiKey) }
                .contentType(MediaType.APPLICATION_JSON)
                .body(body(model, request))
                .retrieve()
                .body<Map<String, Any?>>()
        } catch (exception: RestClientException) {
            log.warn("오픈소스 모델을 부르지 못했습니다: {}", exception.javaClass.simpleName)
            return null
        }
        return response?.let(::content)?.takeIf { it.isNotBlank() }
    }

    data class Request(
        val system: String,
        val prompt: String,
        val schemaName: String,
        val schema: Map<String, Any>,
        val reasoningEffort: String,
        val maxTokens: Int,
    )

    private fun body(model: String, request: Request) = mapOf(
        "model" to model,
        "messages" to listOf(
            mapOf("role" to "system", "content" to request.system),
            mapOf("role" to "user", "content" to request.prompt),
        ),
        "max_tokens" to request.maxTokens,
        "reasoning_effort" to request.reasoningEffort,
        "response_format" to mapOf(
            "type" to "json_schema",
            "json_schema" to mapOf("name" to request.schemaName, "strict" to true, "schema" to request.schema),
        ),
    )

    /** 길이 제한에 걸려 끊긴(length) 답은 JSON 이 깨져 있으니 버린다. 생각(reasoning)은 content 에 들지 않는다. */
    private fun content(response: Map<String, Any?>): String? {
        val choice = (response["choices"] as? List<*>)?.firstOrNull() as? Map<*, *> ?: return null
        if (choice["finish_reason"] != "stop") return null
        return (choice["message"] as? Map<*, *>)?.get("content") as? String
    }

    companion object {
        private val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(2)
    }
}

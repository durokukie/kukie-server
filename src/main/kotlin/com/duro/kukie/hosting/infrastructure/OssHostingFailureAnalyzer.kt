package com.duro.kukie.hosting.infrastructure

import com.duro.kukie.global.config.properties.HostingProperties
import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.global.util.logger
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel.Provider
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModelSettings
import com.duro.kukie.hosting.application.port.out.HostingFailureAnalyzer.Answer
import com.duro.kukie.hosting.exception.HostingAnalysisFailedException
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.body
import java.net.http.HttpClient
import java.time.Duration

/** 직접 서빙하는 오픈소스 모델을 OpenAI 호환 Chat Completions 로 부른다. 답 모양은 vLLM structured outputs 로 강제한다. */
@Component
class OssHostingFailureAnalyzer internal constructor(
    private val restClient: RestClient,
    private val hostingProperties: HostingProperties,
    private val ossLlmProperties: OssLlmProperties,
    private val settings: HostingAnalysisModelSettings,
) : HostingModelClient {

    // 꺼진 Pod 를 오래 기다리면 OpenAI 로 넘어갈 시간이 없다(API 앞 CloudFront 60초)
    @Autowired
    constructor(
        restClientBuilder: RestClient.Builder,
        hostingProperties: HostingProperties,
        ossLlmProperties: OssLlmProperties,
        settings: HostingAnalysisModelSettings,
    ) : this(
        restClientBuilder
            .requestFactory(JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build()).apply { setReadTimeout(READ_TIMEOUT) })
            .build(),
        hostingProperties,
        ossLlmProperties,
        settings,
    )

    private val log = logger()

    override val name = "oss"

    override val enabled: Boolean
        get() = target() != null

    override fun analyze(system: String, prompt: String, answer: Answer): String {
        val (baseUrl, model) = target() ?: throw HostingAnalysisFailedException()
        val response = try {
            restClient.post()
                .uri(baseUrl.trimEnd('/') + "/chat/completions")
                .headers { if (ossLlmProperties.apiKey.isNotBlank()) it.setBearerAuth(ossLlmProperties.apiKey) }
                .contentType(MediaType.APPLICATION_JSON)
                .body(request(model, system, prompt, answer))
                .retrieve()
                .body<Map<String, Any?>>()
        } catch (exception: RestClientException) {
            log.warn("오픈소스 모델을 부르지 못했습니다: {}", exception.javaClass.simpleName)
            throw HostingAnalysisFailedException()
        }
        return response?.let(::content)?.takeIf { it.isNotBlank() } ?: throw HostingAnalysisFailedException()
    }

    /** 저장된 설정이 있으면 그것을, 없으면 환경 변수를 쓴다. 쓸 수 없으면 null. */
    private fun target(): Pair<String, String>? {
        val saved = settings.get() ?: return ossLlmProperties.takeIf { it.enabled }?.let { it.baseUrl to it.model }
        if (saved.provider != Provider.OSS) return null
        val baseUrl = saved.baseUrl ?: ossLlmProperties.baseUrl
        val model = saved.model ?: ossLlmProperties.model
        return (baseUrl to model).takeIf { baseUrl.isNotBlank() && model.isNotBlank() }
    }

    private fun request(model: String, system: String, prompt: String, answer: Answer) = mapOf(
        "model" to model,
        "messages" to listOf(
            mapOf("role" to "system", "content" to system),
            mapOf("role" to "user", "content" to prompt),
        ),
        "max_tokens" to MAX_OUTPUT_TOKENS,
        "reasoning_effort" to hostingProperties.analysisEffort,
        "response_format" to mapOf(
            "type" to "json_schema",
            "json_schema" to mapOf(
                "name" to HostingAnswerFormats.nameOf(answer),
                "strict" to true,
                "schema" to HostingAnswerFormats.schemaOf(answer),
            ),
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
        private val READ_TIMEOUT: Duration = Duration.ofSeconds(20)

        // 생각 토큰도 여기에 든다
        private const val MAX_OUTPUT_TOKENS = 8000
    }
}

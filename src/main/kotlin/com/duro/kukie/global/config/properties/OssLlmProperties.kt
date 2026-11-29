package com.duro.kukie.global.config.properties

import org.springframework.boot.context.properties.ConfigurationProperties

/** 직접 서빙하는 오픈소스 LLM(vLLM 등 OpenAI 호환 Chat Completions). 주소나 모델이 비어 있으면 OpenAI 만 쓴다. */
@ConfigurationProperties(prefix = "oss-llm")
data class OssLlmProperties(
    /** `/v1` 까지 포함한 주소. 예: https://<pod>-8000.proxy.runpod.net/v1 */
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
) {
    val enabled: Boolean
        get() = baseUrl.isNotBlank() && model.isNotBlank()
}

package com.duro.kukie.llmmodel.application

import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.llmmodel.application.port.out.LlmModel
import com.duro.kukie.llmmodel.application.port.out.LlmModel.Provider
import com.duro.kukie.llmmodel.presentation.dto.response.LlmModelResponse

internal fun viewOf(saved: LlmModel?, properties: OssLlmProperties): LlmModelResponse {
    if (saved == null) {
        return if (properties.enabled) {
            LlmModelResponse(Provider.OSS.name, properties.baseUrl, properties.model, DEFAULT, properties.apiKey.isNotBlank())
        } else {
            LlmModelResponse(Provider.OPENAI.name, null, null, DEFAULT, properties.apiKey.isNotBlank())
        }
    }
    if (saved.provider == Provider.OPENAI) return LlmModelResponse(Provider.OPENAI.name, null, null, SAVED, properties.apiKey.isNotBlank())
    return LlmModelResponse(
        Provider.OSS.name,
        saved.baseUrl ?: properties.baseUrl,
        saved.model ?: properties.model,
        SAVED,
        properties.apiKey.isNotBlank(),
    )
}

private const val DEFAULT = "DEFAULT"
private const val SAVED = "SAVED"

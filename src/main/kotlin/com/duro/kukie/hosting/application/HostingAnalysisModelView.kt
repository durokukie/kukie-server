package com.duro.kukie.hosting.application

import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel.Provider
import com.duro.kukie.hosting.presentation.dto.response.HostingAnalysisModelResponse

internal fun viewOf(saved: HostingAnalysisModel?, properties: OssLlmProperties): HostingAnalysisModelResponse {
    if (saved == null) {
        return if (properties.enabled) {
            HostingAnalysisModelResponse(Provider.OSS.name, properties.baseUrl, properties.model, DEFAULT, properties.apiKey.isNotBlank())
        } else {
            HostingAnalysisModelResponse(Provider.OPENAI.name, null, null, DEFAULT, properties.apiKey.isNotBlank())
        }
    }
    if (saved.provider == Provider.OPENAI) return HostingAnalysisModelResponse(Provider.OPENAI.name, null, null, SAVED, properties.apiKey.isNotBlank())
    return HostingAnalysisModelResponse(
        Provider.OSS.name,
        saved.baseUrl ?: properties.baseUrl,
        saved.model ?: properties.model,
        SAVED,
        properties.apiKey.isNotBlank(),
    )
}

private const val DEFAULT = "DEFAULT"
private const val SAVED = "SAVED"

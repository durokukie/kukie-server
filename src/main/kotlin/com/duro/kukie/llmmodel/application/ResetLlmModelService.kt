package com.duro.kukie.llmmodel.application

import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.llmmodel.application.port.out.LlmModelSettings
import com.duro.kukie.llmmodel.presentation.dto.response.LlmModelResponse
import org.springframework.stereotype.Service

@Service
class ResetLlmModelService(
    private val settings: LlmModelSettings,
    private val ossLlmProperties: OssLlmProperties,
) {

    operator fun invoke(): LlmModelResponse {
        settings.clear()
        return viewOf(null, ossLlmProperties)
    }
}

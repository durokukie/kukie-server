package com.duro.kukie.hosting.application

import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModelSettings
import com.duro.kukie.hosting.presentation.dto.response.HostingAnalysisModelResponse
import org.springframework.stereotype.Service

@Service
class ResetHostingAnalysisModelService(
    private val settings: HostingAnalysisModelSettings,
    private val ossLlmProperties: OssLlmProperties,
) {

    operator fun invoke(): HostingAnalysisModelResponse {
        settings.clear()
        return viewOf(null, ossLlmProperties)
    }
}

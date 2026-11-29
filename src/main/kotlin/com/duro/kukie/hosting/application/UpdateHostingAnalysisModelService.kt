package com.duro.kukie.hosting.application

import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.hosting.application.port.`in`.UpdateHostingAnalysisModelCommand
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel.Provider
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModelSettings
import com.duro.kukie.hosting.exception.HostingAnalysisModelInvalidException
import com.duro.kukie.hosting.presentation.dto.response.HostingAnalysisModelResponse
import org.springframework.stereotype.Service
import java.net.URI

@Service
class UpdateHostingAnalysisModelService(
    private val settings: HostingAnalysisModelSettings,
    private val ossLlmProperties: OssLlmProperties,
) {

    operator fun invoke(command: UpdateHostingAnalysisModelCommand): HostingAnalysisModelResponse {
        val model = if (command.provider == Provider.OPENAI) {
            HostingAnalysisModel(Provider.OPENAI)
        } else {
            val baseUrl = command.baseUrl ?: ossLlmProperties.baseUrl
            val name = command.model ?: ossLlmProperties.model
            // 오픈소스 모델 키를 이 주소로 보내므로 평문 http 는 받지 않는다
            if (!isHttps(baseUrl) || name.isBlank()) throw HostingAnalysisModelInvalidException()
            HostingAnalysisModel(Provider.OSS, command.baseUrl, command.model)
        }
        settings.save(model)
        return viewOf(model, ossLlmProperties)
    }

    private fun isHttps(url: String): Boolean = runCatching { URI(url) }.getOrNull()?.let { it.scheme == "https" && !it.host.isNullOrBlank() } ?: false
}

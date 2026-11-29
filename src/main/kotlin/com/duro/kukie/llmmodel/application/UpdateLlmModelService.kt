package com.duro.kukie.llmmodel.application

import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.llmmodel.application.port.`in`.UpdateLlmModelCommand
import com.duro.kukie.llmmodel.application.port.out.LlmModel
import com.duro.kukie.llmmodel.application.port.out.LlmModel.Provider
import com.duro.kukie.llmmodel.application.port.out.LlmModelSettings
import com.duro.kukie.llmmodel.exception.LlmModelInvalidException
import com.duro.kukie.llmmodel.presentation.dto.response.LlmModelResponse
import org.springframework.stereotype.Service
import java.net.URI

@Service
class UpdateLlmModelService(
    private val settings: LlmModelSettings,
    private val ossLlmProperties: OssLlmProperties,
) {

    operator fun invoke(command: UpdateLlmModelCommand): LlmModelResponse {
        val model = if (command.provider == Provider.OPENAI) {
            LlmModel(Provider.OPENAI)
        } else {
            val baseUrl = command.baseUrl ?: ossLlmProperties.baseUrl
            val name = command.model ?: ossLlmProperties.model
            // 오픈소스 모델 키를 이 주소로 보내므로 평문 http 는 받지 않는다
            if (!isHttps(baseUrl) || name.isBlank()) throw LlmModelInvalidException()
            LlmModel(Provider.OSS, command.baseUrl, command.model)
        }
        settings.save(model)
        return viewOf(model, ossLlmProperties)
    }

    private fun isHttps(url: String): Boolean = runCatching { URI(url) }.getOrNull()?.let { it.scheme == "https" && !it.host.isNullOrBlank() } ?: false
}

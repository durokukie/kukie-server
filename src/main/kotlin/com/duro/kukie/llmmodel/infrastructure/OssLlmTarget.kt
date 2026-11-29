package com.duro.kukie.llmmodel.infrastructure

import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.llmmodel.application.port.out.LlmModel.Provider
import com.duro.kukie.llmmodel.application.port.out.LlmModelSettings
import org.springframework.stereotype.Component

/** 지금 물어볼 오픈소스 모델. 저장된 설정이 있으면 그것을, 없으면 환경 변수를 쓴다. */
@Component
class OssLlmTarget(
    private val settings: LlmModelSettings,
    private val properties: OssLlmProperties,
) {

    data class Target(val baseUrl: String, val model: String)

    fun current(): Target? {
        val saved = settings.get() ?: return properties.takeIf { it.enabled }?.let { Target(it.baseUrl, it.model) }
        if (saved.provider != Provider.OSS) return null
        val baseUrl = saved.baseUrl ?: properties.baseUrl
        val model = saved.model ?: properties.model
        return Target(baseUrl, model).takeIf { baseUrl.isNotBlank() && model.isNotBlank() }
    }
}

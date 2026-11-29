package com.duro.kukie.hosting.presentation.dto.request

import com.duro.kukie.hosting.application.port.`in`.UpdateHostingAnalysisModelCommand
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel.Provider
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern

data class UpdateHostingAnalysisModelRequest(
    @field:Schema(description = "OSS 면 오픈소스 모델에 먼저 묻고 실패하면 OpenAI, OPENAI 면 OpenAI 만", example = "OSS")
    @field:NotBlank
    @field:Pattern(regexp = "OSS|OPENAI", message = "provider 는 OSS 나 OPENAI 입니다.")
    val provider: String,
    @field:Schema(description = "OpenAI 호환 주소(/v1 까지). 비우면 환경 변수 OSS_LLM_BASE_URL", example = "https://abc123-8000.proxy.runpod.net/v1")
    val baseUrl: String? = null,
    @field:Schema(description = "모델 이름. 비우면 환경 변수 OSS_LLM_MODEL", example = "nvidia/Qwen3.8-Flash-Next-NVFP4")
    val model: String? = null,
) {
    fun toCommand() = UpdateHostingAnalysisModelCommand(
        provider = Provider.valueOf(provider),
        baseUrl = baseUrl?.trim()?.takeIf { it.isNotEmpty() },
        model = model?.trim()?.takeIf { it.isNotEmpty() },
    )
}

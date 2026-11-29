package com.duro.kukie.hosting.presentation.dto.response

import io.swagger.v3.oas.annotations.media.Schema

data class HostingAnalysisModelResponse(
    @field:Schema(description = "OSS 또는 OPENAI", example = "OSS")
    val provider: String,
    @field:Schema(description = "실제로 쓰는 오픈소스 모델 주소. OPENAI 면 null")
    val baseUrl: String?,
    @field:Schema(description = "실제로 쓰는 오픈소스 모델 이름. OPENAI 면 null")
    val model: String?,
    @field:Schema(description = "SAVED 면 이 API 로 바꾼 값, DEFAULT 면 환경 변수", example = "SAVED")
    val source: String,
    @field:Schema(description = "오픈소스 모델 키(OSS_LLM_API_KEY)가 서버에 있는지. 키 값은 주지 않는다")
    val ossApiKeySet: Boolean,
)

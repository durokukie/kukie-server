package com.duro.kukie.llmmodel.presentation

import com.duro.kukie.auth.exception.InvalidInternalTokenException
import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.llmmodel.exception.LlmModelInvalidException
import com.duro.kukie.llmmodel.presentation.dto.request.UpdateLlmModelRequest
import com.duro.kukie.llmmodel.presentation.dto.response.LlmModelResponse
import io.swagger.v3.oas.annotations.Operation
import org.springframework.http.ResponseEntity

interface InternalLlmModelControllerDocs {

    @Operation(summary = "[내부] Kukie LLM 모델 보기", description = "지금 쓰는 모델(OSS/OPENAI)과 주소를 줍니다. 키 값은 주지 않습니다.")
    @ApiErrorResponses(InvalidInternalTokenException::class)
    fun getLlmModel(): ResponseEntity<LlmModelResponse>

    @Operation(
        summary = "[내부] Kukie LLM 모델 바꾸기",
        description = "서버·에이전트를 다시 띄우지 않고 바로 바뀝니다(에이전트는 30초 안). 배포 실패 분석·보고서 정리·에이전트 대화·판단 가이드·대화 제목에 같이 적용됩니다. " +
            "OSS 면 오픈소스 모델에 먼저 묻고, 꺼져 있거나 답이 없으면 원래 모델이 답합니다. " +
            "baseUrl·model 을 비우면 환경 변수 값을 씁니다. 키는 언제나 환경 변수 OSS_LLM_API_KEY 입니다.",
    )
    @ApiErrorResponses(InvalidInternalTokenException::class, LlmModelInvalidException::class)
    fun updateLlmModel(request: UpdateLlmModelRequest): ResponseEntity<LlmModelResponse>

    @Operation(summary = "[내부] Kukie LLM 모델 되돌리기", description = "바꾼 값을 지우고 환경 변수 설정으로 돌아갑니다.")
    @ApiErrorResponses(InvalidInternalTokenException::class)
    fun resetLlmModel(): ResponseEntity<LlmModelResponse>
}

package com.duro.kukie.hosting.presentation

import com.duro.kukie.auth.exception.InvalidInternalTokenException
import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.hosting.exception.HostingAnalysisModelInvalidException
import com.duro.kukie.hosting.presentation.dto.request.UpdateHostingAnalysisModelRequest
import com.duro.kukie.hosting.presentation.dto.response.HostingAnalysisModelResponse
import io.swagger.v3.oas.annotations.Operation
import org.springframework.http.ResponseEntity

interface InternalHostingAnalysisModelControllerDocs {

    @Operation(summary = "[내부] 배포 실패 분석 모델 보기", description = "지금 쓰는 모델(OSS/OPENAI)과 주소를 줍니다. 키 값은 주지 않습니다.")
    @ApiErrorResponses(InvalidInternalTokenException::class)
    fun getHostingAnalysisModel(): ResponseEntity<HostingAnalysisModelResponse>

    @Operation(
        summary = "[내부] 배포 실패 분석 모델 바꾸기",
        description = "서버를 다시 띄우지 않고 바로 바뀝니다. OSS 면 오픈소스 모델에 먼저 묻고, 꺼져 있거나 답이 없으면 OpenAI 가 답합니다. " +
            "baseUrl·model 을 비우면 환경 변수 값을 씁니다. 키는 언제나 환경 변수 OSS_LLM_API_KEY 입니다.",
    )
    @ApiErrorResponses(InvalidInternalTokenException::class, HostingAnalysisModelInvalidException::class)
    fun updateHostingAnalysisModel(request: UpdateHostingAnalysisModelRequest): ResponseEntity<HostingAnalysisModelResponse>

    @Operation(summary = "[내부] 배포 실패 분석 모델 되돌리기", description = "바꾼 값을 지우고 환경 변수 설정으로 돌아갑니다.")
    @ApiErrorResponses(InvalidInternalTokenException::class)
    fun resetHostingAnalysisModel(): ResponseEntity<HostingAnalysisModelResponse>
}

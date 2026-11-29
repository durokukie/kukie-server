package com.duro.kukie.llmmodel.exception

import com.duro.kukie.global.exception.ErrorCode
import org.springframework.http.HttpStatus

enum class LlmModelErrorCode(
    override val status: HttpStatus,
    override val message: String,
) : ErrorCode {
    LLM_MODEL_INVALID(HttpStatus.BAD_REQUEST, "오픈소스 모델로 바꾸려면 https 주소와 모델 이름이 필요합니다."),
    ;

    override val code: String
        get() = name
}

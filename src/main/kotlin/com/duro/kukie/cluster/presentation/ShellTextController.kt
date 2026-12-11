package com.duro.kukie.cluster.presentation

import com.duro.kukie.global.exception.BusinessException
import com.duro.kukie.global.exception.GlobalErrorCode
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler

/**
 * 고객의 클라우드 셸(AWS CloudShell·OCI Cloud Shell)이 부르는 공개 API 의 공통 부분. 셸이 읽도록 답과 오류를 JSON 이 아닌
 * `Kukie: <문구> (<코드>)` 한 줄 글(text/plain)로 준다. 상태·문구를 바꿀 오류만 [shellError] 에서 고른다.
 */
abstract class ShellTextController {

    /** 이 경로에서 상태나 문구를 바꿀 오류. null 이면 오류 코드 그대로다. */
    protected open fun shellError(e: BusinessException): Pair<HttpStatusCode, String>? = null

    @ExceptionHandler(BusinessException::class)
    fun handleBusinessException(e: BusinessException): ResponseEntity<String> {
        val (status, message) = shellError(e) ?: (e.errorCode.status to e.message)
        return ResponseEntity.status(status).contentType(TEXT).body(line("Kukie: $message (${e.errorCode.code})"))
    }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidationException(e: MethodArgumentNotValidException): ResponseEntity<String> {
        val message = e.bindingResult.fieldErrors.firstOrNull()?.defaultMessage ?: GlobalErrorCode.BAD_REQUEST.message
        return badRequest(message)
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleNotReadableException(e: HttpMessageNotReadableException): ResponseEntity<String> =
        badRequest(GlobalErrorCode.BAD_REQUEST.message)

    private fun badRequest(message: String): ResponseEntity<String> =
        ResponseEntity.badRequest().contentType(TEXT).body(line("Kukie: $message (${GlobalErrorCode.BAD_REQUEST.code})"))

    protected fun text(message: String): ResponseEntity<String> = ResponseEntity.ok().contentType(TEXT).body(line(message))

    private fun line(message: String) = "$message\n"

    protected companion object {
        val TEXT = MediaType("text", "plain", Charsets.UTF_8)
    }
}

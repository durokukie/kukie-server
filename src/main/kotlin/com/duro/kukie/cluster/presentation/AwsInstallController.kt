package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.application.CompleteAwsInstallService
import com.duro.kukie.cluster.application.GetAwsInstallTemplateService
import com.duro.kukie.cluster.exception.ClusterErrorCode
import com.duro.kukie.cluster.presentation.dto.request.CompleteAwsInstallRequest
import com.duro.kukie.global.exception.BusinessException
import com.duro.kukie.global.exception.GlobalErrorCode
import jakarta.validation.Valid
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 고객의 AWS CloudShell 이 부르는 공개 API. 로그인 없이 연결 코드(256비트, 1시간, 연결을 마치면 지움)로만 연다.
 * 셸이 읽도록 오류도 JSON 이 아닌 한 줄 글로 준다. 방금 만든 역할을 아직 맡을 수 없으면 503 을 주어 `curl --retry` 가
 * 다시 부르게 한다(curl 은 408·429·500·502·503·504 만 다시 부른다).
 */
@RestController
@RequestMapping("/aws/install/{code}")
class AwsInstallController(
    private val getAwsInstallTemplateService: GetAwsInstallTemplateService,
    private val completeAwsInstallService: CompleteAwsInstallService,
) : AwsInstallControllerDocs {

    @GetMapping("/template")
    override fun getAwsInstallTemplate(@PathVariable code: String): ResponseEntity<String> =
        ResponseEntity.ok()
            .contentType(YAML)
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .body(getAwsInstallTemplateService(code))

    @PostMapping("/complete")
    override fun completeAwsInstall(
        @PathVariable code: String,
        @RequestBody @Valid request: CompleteAwsInstallRequest,
    ): ResponseEntity<String> =
        ResponseEntity.ok()
            .contentType(TEXT)
            .body(line(completeAwsInstallService(code, checkNotNull(request.accountId))))

    @ExceptionHandler(BusinessException::class)
    fun handleBusinessException(e: BusinessException): ResponseEntity<String> {
        val status = if (e.errorCode == ClusterErrorCode.AWS_ROLE_NOT_ASSUMABLE) HttpStatus.SERVICE_UNAVAILABLE else e.errorCode.status
        val message = if (e.errorCode == ClusterErrorCode.AWS_ROLE_NOT_ASSUMABLE) ROLE_NOT_READY else e.message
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

    private fun line(message: String) = "$message\n"

    companion object {
        private val YAML = MediaType("application", "yaml", Charsets.UTF_8)
        private val TEXT = MediaType("text", "plain", Charsets.UTF_8)
        private const val ROLE_NOT_READY =
            "방금 만든 역할을 아직 맡을 수 없습니다. 역할이 AWS 에 퍼지는 데 몇 초 걸립니다. 계속 실패하면 스택이 만들어졌는지 확인해 주세요."
    }
}

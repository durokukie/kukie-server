package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.application.CompleteAwsInstallService
import com.duro.kukie.cluster.application.GetAwsInstallTemplateService
import com.duro.kukie.cluster.exception.ClusterErrorCode
import com.duro.kukie.cluster.presentation.dto.request.CompleteAwsInstallRequest
import com.duro.kukie.global.exception.BusinessException
import jakarta.validation.Valid
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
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
) : ShellTextController(), AwsInstallControllerDocs {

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
        text(completeAwsInstallService(code, checkNotNull(request.accountId)))

    override fun shellError(e: BusinessException): Pair<HttpStatusCode, String>? =
        if (e.errorCode == ClusterErrorCode.AWS_ROLE_NOT_ASSUMABLE) HttpStatus.SERVICE_UNAVAILABLE to ROLE_NOT_READY else null

    companion object {
        private val YAML = MediaType("application", "yaml", Charsets.UTF_8)
        private const val ROLE_NOT_READY =
            "방금 만든 역할을 아직 맡을 수 없습니다. 역할이 AWS 에 퍼지는 데 몇 초 걸립니다. 계속 실패하면 스택이 만들어졌는지 확인해 주세요."
    }
}

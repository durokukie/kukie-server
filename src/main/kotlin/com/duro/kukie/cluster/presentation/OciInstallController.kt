package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.application.CompleteOciInstallService
import com.duro.kukie.cluster.application.GetOciInstallScriptService
import com.duro.kukie.cluster.application.OkeInstallScript
import com.duro.kukie.cluster.exception.ClusterErrorCode
import com.duro.kukie.cluster.presentation.dto.request.CompleteOciInstallRequest
import com.duro.kukie.global.exception.BusinessException
import jakarta.validation.Valid
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 고객의 OCI Cloud Shell 이 부르는 Oracle 계정 연결 공개 API. 로그인 없이 연결 코드(256비트, 1시간, 연결을 마치면 지움)로만 연다
 * (/oke/install 과 같다). 방금 만든 신뢰 설정·정책이 아직 퍼지지 않아 토큰 교환이나 OKE 목록 읽기가 거절되면 503 을 주어
 * `curl --retry` 가 다시 부르게 한다.
 */
@RestController
@RequestMapping("/oci/install/{code}")
class OciInstallController(
    private val getOciInstallScriptService: GetOciInstallScriptService,
    private val completeOciInstallService: CompleteOciInstallService,
) : ShellTextController(), OciInstallControllerDocs {

    @GetMapping("/script")
    override fun getOciInstallScript(@PathVariable code: String): ResponseEntity<String> {
        val (status, body) = try {
            ResponseEntity.ok() to getOciInstallScriptService(code)
        } catch (e: BusinessException) {
            ResponseEntity.status(e.errorCode.status) to OkeInstallScript.failure("Kukie: ${e.message} (${e.errorCode.code})")
        }
        return status.contentType(TEXT).header(HttpHeaders.CACHE_CONTROL, "no-store").body(body)
    }

    @PostMapping("/complete")
    override fun completeOciInstall(
        @PathVariable code: String,
        @RequestBody @Valid request: CompleteOciInstallRequest,
    ): ResponseEntity<String> =
        text(completeOciInstallService(request.toCommand(code)))

    override fun shellError(e: BusinessException): Pair<HttpStatusCode, String>? =
        if (e.errorCode == ClusterErrorCode.OCI_TOKEN_EXCHANGE_FAILED || e.errorCode == ClusterErrorCode.OCI_ACCESS_DENIED) {
            HttpStatus.SERVICE_UNAVAILABLE to "$NOT_READY ${e.message}"
        } else {
            null
        }

    companion object {
        private const val NOT_READY = "방금 만든 설정이 아직 OCI 에 퍼지지 않았을 수 있습니다(몇십 초 걸립니다)."
    }
}

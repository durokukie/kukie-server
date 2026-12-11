package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.application.CompleteOkeInstallService
import com.duro.kukie.cluster.application.GetOkeInstallScriptService
import com.duro.kukie.cluster.application.OkeInstallScript
import com.duro.kukie.cluster.presentation.dto.request.CompleteOkeInstallRequest
import com.duro.kukie.global.exception.BusinessException
import jakarta.validation.Valid
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 고객의 OCI Cloud Shell 이 부르는 공개 API. 로그인 없이 연결 코드(256비트, 1시간, 등록을 마치면 지움)로만 연다.
 * 경로 변수 이름이 teamId 가 아니라 팀 권한 인터셉터 대상이 아니고, @Authenticated 가 없어 인증 없이 열린다(/aws/install 과 같다).
 * 스크립트를 줄 수 없으면(코드가 없거나 만료) 셸이 그대로 돌려 까닭을 찍고 실패하는 스크립트를 준다 — 명령이 `curl -f` 없이
 * 받아 돌리기 때문이다. 등록 마치기의 답·오류는 `Kukie: <문구> (<코드>)` 한 줄 글이다.
 */
@RestController
@RequestMapping("/oke/install/{code}")
class OkeInstallController(
    private val getOkeInstallScriptService: GetOkeInstallScriptService,
    private val completeOkeInstallService: CompleteOkeInstallService,
) : ShellTextController(), OkeInstallControllerDocs {

    @GetMapping("/script")
    override fun getOkeInstallScript(@PathVariable code: String): ResponseEntity<String> {
        val (status, body) = try {
            ResponseEntity.ok() to getOkeInstallScriptService(code)
        } catch (e: BusinessException) {
            ResponseEntity.status(e.errorCode.status) to OkeInstallScript.failure("Kukie: ${e.message} (${e.errorCode.code})")
        }
        return status.contentType(TEXT).header(HttpHeaders.CACHE_CONTROL, "no-store").body(body)
    }

    @PostMapping("/complete")
    override fun completeOkeInstall(
        @PathVariable code: String,
        @RequestBody @Valid request: CompleteOkeInstallRequest,
    ): ResponseEntity<String> =
        text(completeOkeInstallService(code, checkNotNull(request.kubeconfig), request.clusterName))
}

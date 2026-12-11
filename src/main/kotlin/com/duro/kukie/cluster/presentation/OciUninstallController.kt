package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.application.OciInstallScript
import com.duro.kukie.cluster.application.OkeInstallScript
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Oracle 계정 연결 해제 뒤 고객이 OCI Cloud Shell 에서 돌릴 지우기 스크립트. 로그인 없이 열린다 — 이름(kukie-<12자리>)만 채운
 * 정적 스크립트라 비밀 값이 없고, 고객 테넌시에서 관리자 권한으로 돌려야 무언가를 지울 수 있다.
 */
@RestController
@RequestMapping("/oci/uninstall/{name}")
class OciUninstallController(
    private val ociInstallScript: OciInstallScript,
) : OciUninstallControllerDocs {

    @GetMapping("/script")
    override fun getOciUninstallScript(@PathVariable name: String): ResponseEntity<String> {
        val (status, body) = if (OciInstallScript.NAME.matches(name)) {
            HttpStatus.OK to ociInstallScript.uninstall(name)
        } else {
            HttpStatus.NOT_FOUND to OkeInstallScript.failure("Kukie: Kukie 가 만든 이름이 아닙니다. Kukie 화면이 준 명령을 그대로 붙여 넣어 주세요.")
        }
        return ResponseEntity.status(status).contentType(TEXT).header(HttpHeaders.CACHE_CONTROL, "no-store").body(body)
    }

    private companion object {
        val TEXT = MediaType("text", "plain", Charsets.UTF_8)
    }
}

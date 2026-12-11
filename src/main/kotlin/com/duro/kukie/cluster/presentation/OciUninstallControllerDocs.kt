package com.duro.kukie.cluster.presentation

import io.swagger.v3.oas.annotations.Operation
import org.springframework.http.ResponseEntity

interface OciUninstallControllerDocs {

    @Operation(
        summary = "OCI Cloud Shell 한 줄: Oracle 계정 연결 지우기 스크립트 (공개)",
        description = "로그인 없이 엽니다. 연결 해제가 준 이름(kukie-<12자리 hex>)의 신뢰 설정·기밀 앱·IAM 정책·그룹·서비스 사용자를 지우는 " +
            "bash 스크립트(text/plain)를 줍니다. 비밀 값이 없고, 고객이 자기 테넌시에서 관리자로 돌려야 지울 수 있습니다. 이름 꼴이 " +
            "틀리면 404 와 함께 까닭을 찍고 실패하는 짧은 스크립트를 줍니다.",
    )
    fun getOciUninstallScript(name: String): ResponseEntity<String>
}

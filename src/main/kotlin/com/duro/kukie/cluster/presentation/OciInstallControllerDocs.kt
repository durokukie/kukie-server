package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.exception.OciAccessDeniedException
import com.duro.kukie.cluster.exception.OciInstallCodeNotFoundException
import com.duro.kukie.cluster.exception.OciInstallInvalidException
import com.duro.kukie.cluster.exception.OciInstallTooManyAttemptsException
import com.duro.kukie.cluster.exception.OciTokenExchangeFailedException
import com.duro.kukie.cluster.exception.OciUnreachableException
import com.duro.kukie.cluster.presentation.dto.request.CompleteOciInstallRequest
import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.team.exception.NotTeamAdminException
import com.duro.kukie.team.exception.NotTeamMemberException
import io.swagger.v3.oas.annotations.Operation
import org.springframework.http.ResponseEntity

interface OciInstallControllerDocs {

    @Operation(
        summary = "OCI Cloud Shell 한 줄: Oracle 계정 연결 스크립트 받기 (공개)",
        description = "로그인 없이 연결 코드로 엽니다. 이 코드의 공개 API 주소, 고객 테넌시에 만들 이름, 팀 OIDC 발급자·sub, 공개 키를 얻을 곳" +
            "(JWKS 주소 또는 설정한 인증서)을 채운 bash 스크립트(text/plain)를 줍니다. 비밀 값은 들어 있지 않고 코드를 쓰지도 않습니다. " +
            "코드가 없거나 만료됐으면 그 상태 코드와 함께 까닭을 찍고 실패하는 짧은 스크립트를 줍니다.",
    )
    @ApiErrorResponses(OciInstallCodeNotFoundException::class)
    fun getOciInstallScript(code: String): ResponseEntity<String>

    @Operation(
        summary = "OCI Cloud Shell 한 줄: Oracle 계정 연결 마치기 (공개)",
        description = "로그인 없이 연결 코드로 엽니다. 스크립트가 만든(또는 다시 읽은) 테넌시·홈 리전·구독 리전·identity domain 주소·범위·" +
            "서비스 사용자·기밀 앱 client id/secret·신뢰 설정 ID 를 받습니다(secret 은 본문으로만, 응답·로그에 내지 않음). 저장하기 전에 " +
            "Kukie 가 실제로 팀 OIDC 토큰을 UPST 로 맞바꾸고 홈 리전의 범위 컴파트먼트에서 OKE 목록을 읽어 봅니다. 아직 퍼지지 않아 " +
            "거절되면 503 이라 스크립트의 curl 이 다시 부릅니다. 코드를 만든 팀 관리자의 이름으로 저장하고(같은 테넌시면 바꿈) 코드를 " +
            "지웁니다. 한 코드로 60번까지 시도할 수 있습니다. 답과 오류는 셸이 읽을 한 줄 글(text/plain)입니다.",
    )
    @ApiErrorResponses(
        OciInstallCodeNotFoundException::class,
        OciInstallTooManyAttemptsException::class,
        NotTeamMemberException::class,
        NotTeamAdminException::class,
        OciInstallInvalidException::class,
        OciTokenExchangeFailedException::class,
        OciAccessDeniedException::class,
        OciUnreachableException::class,
    )
    fun completeOciInstall(code: String, request: CompleteOciInstallRequest): ResponseEntity<String>
}

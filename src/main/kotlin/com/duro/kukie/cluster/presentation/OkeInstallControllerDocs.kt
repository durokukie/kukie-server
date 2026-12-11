package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.exception.ClusterAlreadyRegisteredException
import com.duro.kukie.cluster.exception.ClusterApiUnreachableException
import com.duro.kukie.cluster.exception.ClusterNameTakenException
import com.duro.kukie.cluster.exception.ClusterTokenRejectedException
import com.duro.kukie.cluster.exception.KubeconfigRejectedException
import com.duro.kukie.cluster.exception.NamespaceNotFoundException
import com.duro.kukie.cluster.exception.OkeInstallCodeNotFoundException
import com.duro.kukie.cluster.exception.OkeInstallTooManyAttemptsException
import com.duro.kukie.cluster.presentation.dto.request.CompleteOkeInstallRequest
import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.team.exception.NotTeamAdminException
import com.duro.kukie.team.exception.NotTeamMemberException
import io.swagger.v3.oas.annotations.Operation
import org.springframework.http.ResponseEntity

interface OkeInstallControllerDocs {

    @Operation(
        summary = "OCI Cloud Shell 한 줄: 스크립트 받기 (공개)",
        description = "로그인 없이 연결 코드로 엽니다. 코드를 만들 때 고른 권한·namespace 와 이 코드의 공개 API 주소를 채운 bash " +
            "스크립트(text/plain)를 줍니다. 비밀 값은 들어 있지 않고 코드를 쓰지도 않습니다. 코드가 없거나 만료됐으면 그 상태 코드와 " +
            "함께, 까닭을 찍고 실패하는 짧은 스크립트를 줍니다(명령이 그대로 돌리므로).",
    )
    @ApiErrorResponses(OkeInstallCodeNotFoundException::class)
    fun getOkeInstallScript(code: String): ResponseEntity<String>

    @Operation(
        summary = "OCI Cloud Shell 한 줄: 등록 마치기 (공개)",
        description = "로그인 없이 연결 코드로 엽니다. 스크립트가 만든 ServiceAccount 토큰 kubeconfig 와 OKE 클러스터 이름을 받아, " +
            "코드를 만든 팀 관리자의 이름으로 kubeconfig 등록과 똑같이 등록합니다. 그 전에 Kukie 서버가 그 주소·토큰으로 기본 " +
            "namespace 를 읽어 봅니다 — 닿지 못하면 502(CLUSTER_API_UNREACHABLE, 접근 허용 IP 안내)입니다. 화면에서 이름을 정하지 " +
            "않았으면 OKE 이름으로, 겹치면 -2, -3… 을 붙여 등록합니다. 성공하면 코드를 지웁니다. 한 코드로 60번까지 시도할 수 " +
            "있습니다. 답과 오류는 셸이 읽을 한 줄 글(text/plain)입니다.",
    )
    @ApiErrorResponses(
        OkeInstallCodeNotFoundException::class,
        OkeInstallTooManyAttemptsException::class,
        NotTeamMemberException::class,
        NotTeamAdminException::class,
        KubeconfigRejectedException::class,
        ClusterApiUnreachableException::class,
        ClusterTokenRejectedException::class,
        NamespaceNotFoundException::class,
        ClusterNameTakenException::class,
        ClusterAlreadyRegisteredException::class,
    )
    fun completeOkeInstall(code: String, request: CompleteOkeInstallRequest): ResponseEntity<String>
}

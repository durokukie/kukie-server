package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.exception.OkeInstallOptionsInvalidException
import com.duro.kukie.cluster.presentation.dto.request.IssueOkeInstallCodeRequest
import com.duro.kukie.cluster.presentation.dto.response.OkeInstallCodeResponse
import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.team.exception.NotTeamAdminException
import com.duro.kukie.team.exception.NotTeamMemberException
import io.swagger.v3.oas.annotations.Operation
import org.springframework.http.ResponseEntity
import java.util.UUID

interface OkeClusterControllerDocs {

    @Operation(
        summary = "OCI Cloud Shell 한 줄 연결 명령 만들기",
        description = "고른 권한(full: cluster-admin, limited: 고른 namespace 마다 edit)·기본 namespace·표시 이름(선택)을 담은 " +
            "1회용 연결 코드(1시간)를 만들고, 고객이 OCI Cloud Shell 에 붙여 넣을 한 줄 명령(command)을 줍니다. 명령은 공개 API " +
            "(/oke/install/{code}/script)의 스크립트를 받아, 지금 리전의 OKE 클러스터를 고르고 Kukie 전용 ServiceAccount 와 권한을 " +
            "만든 뒤 그 토큰 kubeconfig 로 등록을 마칩니다(/oke/install/{code}/complete). 화면은 클러스터 목록을 다시 읽어 등록됐는지 " +
            "봅니다. kube-*·kukie-system·argocd 처럼 시스템·컨트롤러가 쓰는 namespace 는 고를 수 없습니다. 같은 팀에서 같은 관리자가 " +
            "다시 만들면 앞 코드는 못 씁니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(NotTeamMemberException::class, NotTeamAdminException::class, OkeInstallOptionsInvalidException::class)
    fun issueOkeInstallCode(userId: UUID, request: IssueOkeInstallCodeRequest): ResponseEntity<OkeInstallCodeResponse>
}

package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.exception.AwsRoleNotAssumableException
import com.duro.kukie.cluster.exception.ClusterHasActiveRunException
import com.duro.kukie.cluster.exception.ClusterInUseException
import com.duro.kukie.cluster.exception.ClusterNameTakenException
import com.duro.kukie.cluster.exception.ClusterNotFoundException
import com.duro.kukie.cluster.exception.ClusterProviderMismatchException
import com.duro.kukie.cluster.exception.EksAccessDeniedException
import com.duro.kukie.cluster.exception.EksClusterNotFoundException
import com.duro.kukie.cluster.exception.KubeconfigRejectedException
import com.duro.kukie.cluster.exception.NothingToUpdateException
import com.duro.kukie.cluster.presentation.dto.request.RegisterClusterRequest
import com.duro.kukie.cluster.presentation.dto.request.UpdateClusterRequest
import com.duro.kukie.cluster.presentation.dto.response.ClusterConversationCountResponse
import com.duro.kukie.cluster.presentation.dto.response.ClusterEgressResponse
import com.duro.kukie.cluster.presentation.dto.response.ClusterResponse
import com.duro.kukie.cluster.presentation.dto.response.ClusterSetupResponse
import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.team.exception.NotTeamAdminException
import com.duro.kukie.team.exception.NotTeamMemberException
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import org.springframework.http.ResponseEntity
import java.util.UUID

interface ClusterControllerDocs {

    @Operation(
        summary = "클러스터 등록",
        description = "kubeconfig 를 검사해 context 하나를 등록합니다. 팀 관리자만 등록할 수 있습니다. " +
            "exec·auth-provider·파일 경로·사설 주소를 쓰는 kubeconfig 는 거부하며 사유를 message 로 돌려줍니다.",
    )
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiErrorResponses(
        KubeconfigRejectedException::class,
        NotTeamMemberException::class,
        NotTeamAdminException::class,
        ClusterNameTakenException::class,
    )
    fun registerCluster(userId: UUID, request: RegisterClusterRequest): ResponseEntity<ClusterResponse>

    @Operation(
        summary = "클러스터 목록 조회",
        description = "속한 팀의 클러스터를 등록 순으로 조회합니다. teamId 를 주면 그 팀 것만 봅니다.",
    )
    @ApiErrorResponses(NotTeamMemberException::class)
    fun getClusters(userId: UUID, teamId: UUID?): ResponseEntity<List<ClusterResponse>>

    @Operation(
        summary = "Kukie 나가는 주소 조회",
        description = "Kukie 서버가 고객 클러스터 API 로 나가는 공인 주소(CIDR)를 돌려줍니다. 고객이 EKS 공개 엔드포인트" +
            "(publicAccessCidrs)나 OKE API(보안 목록·NSG)에 IP 제한을 걸었다면 이 주소를 허용해야 연결됩니다. " +
            "이 환경에 설정하지 않았으면 빈 목록입니다(환경 변수 KUKIE_EGRESS_CIDRS).",
    )
    fun getClusterEgress(): ResponseEntity<ClusterEgressResponse>

    @Operation(summary = "클러스터 조회", description = "클러스터 하나를 조회합니다. 자격증명은 응답에 없습니다.")
    @ApiErrorResponses(ClusterNotFoundException::class)
    fun getCluster(clusterId: UUID, userId: UUID): ResponseEntity<ClusterResponse>

    @Operation(
        summary = "클러스터 구성 조회",
        description = "EKS 클러스터의 버전·엔드포인트 공개 여부·서비스 CIDR 과 애드온·노드 그룹·서브넷(가용 영역·CIDR)을 조회합니다. " +
            "AWS 역할로 연결하지 않은 클러스터는 status 가 unsupported 이고, 고객 역할이 템플릿 v3 이전이라 " +
            "애드온·노드 그룹·서브넷을 읽지 못하면 status 가 permission_required 이며 목록은 비어 있습니다.",
    )
    @ApiErrorResponses(
        ClusterNotFoundException::class,
        AwsRoleNotAssumableException::class,
        EksClusterNotFoundException::class,
        EksAccessDeniedException::class,
    )
    fun getClusterSetup(clusterId: UUID, userId: UUID): ResponseEntity<ClusterSetupResponse>

    @Operation(
        summary = "클러스터 수정",
        description = "이름·기본 namespace·kubeconfig 를 바꿉니다. 팀 관리자만 할 수 있습니다. " +
            "kubeconfig 를 바꾸면 지문을 다시 계산하고 상태를 disconnected 로 돌립니다. " +
            "EKS 클러스터는 이름만 바꿀 수 있습니다.",
    )
    @ApiErrorResponses(
        NothingToUpdateException::class,
        ClusterProviderMismatchException::class,
        KubeconfigRejectedException::class,
        NotTeamAdminException::class,
        ClusterNotFoundException::class,
        ClusterNameTakenException::class,
    )
    fun updateCluster(clusterId: UUID, userId: UUID, request: UpdateClusterRequest): ResponseEntity<ClusterResponse>

    @Operation(
        summary = "클러스터 삭제",
        description = "클러스터와 자격증명을 삭제합니다. 팀 관리자만 할 수 있습니다. " +
            "이 클러스터를 쓰는 대화가 있으면 삭제할 수 없습니다. " +
            "deleteConversations=true 를 함께 보내면 다른 구성원의 Private 대화를 포함한 그 대화들을 실행 기록·Action Plan 까지 함께 지웁니다. " +
            "되돌릴 수 없으며, 끝나지 않은 요청이 있는 대화가 있으면 아무것도 지우지 않습니다.",
    )
    @ApiResponse(responseCode = "204", description = "No Content")
    @ApiErrorResponses(
        NotTeamAdminException::class,
        ClusterNotFoundException::class,
        ClusterInUseException::class,
        ClusterHasActiveRunException::class,
    )
    fun deleteCluster(clusterId: UUID, userId: UUID, deleteConversations: Boolean): ResponseEntity<Unit>

    @Operation(
        summary = "클러스터의 대화 수",
        description = "이 클러스터를 쓰는 대화 수입니다. 다른 구성원의 Private 대화도 셉니다. 팀 관리자만 볼 수 있습니다.",
    )
    @ApiErrorResponses(
        NotTeamAdminException::class,
        ClusterNotFoundException::class,
    )
    fun getClusterConversationCount(clusterId: UUID, userId: UUID): ResponseEntity<ClusterConversationCountResponse>
}

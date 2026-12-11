package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.exception.ClusterAlreadyRegisteredException
import com.duro.kukie.cluster.exception.ClusterApiUnreachableException
import com.duro.kukie.cluster.exception.ClusterNameTakenException
import com.duro.kukie.cluster.exception.InvalidNamespaceException
import com.duro.kukie.cluster.exception.NamespaceNotFoundException
import com.duro.kukie.cluster.exception.OciAccessDeniedException
import com.duro.kukie.cluster.exception.OciConnectionNotFoundException
import com.duro.kukie.cluster.exception.OciTokenExchangeFailedException
import com.duro.kukie.cluster.exception.OciUnreachableException
import com.duro.kukie.cluster.exception.OkeAccessPendingException
import com.duro.kukie.cluster.exception.OkeClusterNotFoundException
import com.duro.kukie.cluster.exception.OkeClusterNotReadyException
import com.duro.kukie.cluster.exception.OkeEndpointRejectedException
import com.duro.kukie.cluster.exception.OkeRegionNotSubscribedException
import com.duro.kukie.cluster.presentation.dto.request.IssueOciInstallCodeRequest
import com.duro.kukie.cluster.presentation.dto.request.RegisterOkeClusterRequest
import com.duro.kukie.cluster.presentation.dto.response.ClusterResponse
import com.duro.kukie.cluster.presentation.dto.response.OciConnectionResponse
import com.duro.kukie.cluster.presentation.dto.response.OciDisconnectionResponse
import com.duro.kukie.cluster.presentation.dto.response.OciInstallCodeResponse
import com.duro.kukie.cluster.presentation.dto.response.OkeClusterCandidateResponse
import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.team.exception.NotTeamAdminException
import com.duro.kukie.team.exception.NotTeamMemberException
import io.swagger.v3.oas.annotations.Operation
import org.springframework.http.ResponseEntity
import java.util.UUID

interface OciClusterControllerDocs {

    @Operation(
        summary = "Oracle 계정 연결 명령 만들기",
        description = "1회용 연결 코드(1시간)를 만들고, 테넌시·identity domain 관리자가 OCI Cloud Shell 에 붙여 넣을 한 줄 명령(command)을 " +
            "줍니다. 명령은 공개 API(/oci/install/{code}/script)의 스크립트를 받아 범위(테넌시 전체 또는 컴파트먼트 하나)를 고르고, Kukie " +
            "전용 서비스 사용자·그룹·IAM 정책(manage clusters, 단 CLUSTER_CREATE·UPDATE·DELETE 제외 + inspect compartments)·기밀 앱·" +
            "Identity Propagation Trust 를 resourceName 이름으로 만든 뒤 연결을 마칩니다(/oci/install/{code}/complete). 화면은 연결 목록을 " +
            "다시 읽어 연결됐는지 봅니다. 같은 팀에서 같은 관리자가 다시 만들면 앞 코드는 못 씁니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(NotTeamMemberException::class, NotTeamAdminException::class)
    fun issueOciInstallCode(userId: UUID, request: IssueOciInstallCodeRequest): ResponseEntity<OciInstallCodeResponse>

    @Operation(
        summary = "팀의 Oracle 계정 연결 목록",
        description = "연결한 테넌시마다 홈 리전·구독 리전·범위·identity domain 주소를 줍니다. client secret 은 주지 않습니다. 해제한 연결은 " +
            "지워져 보이지 않습니다. 팀 관리자만 볼 수 있습니다.",
    )
    @ApiErrorResponses(NotTeamMemberException::class, NotTeamAdminException::class)
    fun getOciConnections(userId: UUID, teamId: UUID): ResponseEntity<List<OciConnectionResponse>>

    @Operation(
        summary = "Oracle 계정 연결 해제",
        description = "Kukie 쪽 연결(client secret 포함)을 지우고, 고객이 OCI Cloud Shell 에서 Kukie 가 만든 신뢰 설정·앱·정책·그룹·사용자를 " +
            "지울 한 줄 명령(uninstallCommand)을 줍니다. 등록한 OKE 클러스터는 남고, 같은 테넌시를 다시 연결할 때까지 연결할 때 " +
            "409(OCI_CONNECTION_MISSING)입니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(OciConnectionNotFoundException::class, NotTeamAdminException::class)
    fun disconnectOciConnection(userId: UUID, connectionId: UUID): ResponseEntity<OciDisconnectionResponse>

    @Operation(
        summary = "Oracle 계정의 OKE 후보",
        description = "구독한 모든 리전에서 범위 안의 ACTIVE OKE 클러스터를 찾습니다(리소스 검색으로 클러스터가 있는 컴파트먼트를 고르고, 안 되면 " +
            "범위 아래 컴파트먼트를 100개까지 봅니다). 이미 등록했으면 registeredAs 에 Kukie 이름이 있습니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(
        OciConnectionNotFoundException::class,
        NotTeamAdminException::class,
        OciTokenExchangeFailedException::class,
        OciAccessDeniedException::class,
        OciUnreachableException::class,
    )
    fun getOkeCandidates(userId: UUID, connectionId: UUID): ResponseEntity<List<OkeClusterCandidateResponse>>

    @Operation(
        summary = "Oracle 계정으로 OKE 등록",
        description = "클러스터에 ServiceAccount·RoleBinding 을 만들지 않습니다. Kukie 그룹의 IAM 정책이 곧 클러스터 관리자 권한이고, Kukie 는 " +
            "요청마다 OCI 세션 키로 서명한 짧은 토큰(oci ce cluster generate-token 과 같은 v2 토큰)을 씁니다. 등록 전에 그 토큰으로 기본 " +
            "namespace 를 읽어 봅니다 — 닿지 못하면 502(CLUSTER_API_UNREACHABLE, 접근 허용 IP 안내), 권한이 아직 퍼지지 않았으면 " +
            "409(OKE_ACCESS_PENDING)입니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(
        OciConnectionNotFoundException::class,
        NotTeamAdminException::class,
        OkeRegionNotSubscribedException::class,
        InvalidNamespaceException::class,
        ClusterNameTakenException::class,
        OkeClusterNotFoundException::class,
        OkeClusterNotReadyException::class,
        OkeEndpointRejectedException::class,
        ClusterAlreadyRegisteredException::class,
        ClusterApiUnreachableException::class,
        OkeAccessPendingException::class,
        NamespaceNotFoundException::class,
        OciTokenExchangeFailedException::class,
        OciAccessDeniedException::class,
        OciUnreachableException::class,
    )
    fun registerOkeCluster(userId: UUID, connectionId: UUID, request: RegisterOkeClusterRequest): ResponseEntity<ClusterResponse>
}

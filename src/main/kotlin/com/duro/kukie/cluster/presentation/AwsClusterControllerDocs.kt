package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.exception.AwsAccountAlreadyConnectedException
import com.duro.kukie.cluster.exception.AwsAccountMismatchException
import com.duro.kukie.cluster.exception.AwsConnectionNotStartedException
import com.duro.kukie.cluster.exception.AwsRegionNotSupportedException
import com.duro.kukie.cluster.exception.AwsOidcUnreachableException
import com.duro.kukie.cluster.exception.AwsRoleArnMismatchException
import com.duro.kukie.cluster.exception.AwsRoleNotAssumableException
import com.duro.kukie.cluster.exception.AwsTemplateNotReadyException
import com.duro.kukie.cluster.exception.ClusterNameTakenException
import com.duro.kukie.cluster.exception.EksAccessDeniedException
import com.duro.kukie.cluster.exception.EksAccessEntryDisabledException
import com.duro.kukie.cluster.exception.EksClusterNotFoundException
import com.duro.kukie.cluster.exception.EksClusterNotReadyException
import com.duro.kukie.cluster.exception.EksEndpointRejectedException
import com.duro.kukie.cluster.exception.EksNamespaceNotAllowedException
import com.duro.kukie.cluster.exception.InvalidNamespaceException
import com.duro.kukie.cluster.exception.NamespaceGrantPendingException
import com.duro.kukie.cluster.exception.NamespaceNotFoundException
import com.duro.kukie.cluster.presentation.dto.request.AwsTemplateOptionsRequest
import com.duro.kukie.cluster.presentation.dto.request.ConnectAwsRoleRequest
import com.duro.kukie.cluster.presentation.dto.request.GetEksCandidatesRequest
import com.duro.kukie.cluster.presentation.dto.request.IssueAwsInstallCodeRequest
import com.duro.kukie.cluster.presentation.dto.request.RegisterEksClusterRequest
import com.duro.kukie.cluster.presentation.dto.request.StartAwsConnectionRequest
import com.duro.kukie.cluster.presentation.dto.response.AwsConnectionResponse
import com.duro.kukie.cluster.presentation.dto.response.AwsDisconnectionResponse
import com.duro.kukie.cluster.presentation.dto.response.AwsInstallCodeResponse
import com.duro.kukie.cluster.presentation.dto.response.ClusterResponse
import com.duro.kukie.cluster.presentation.dto.response.EksClusterCandidateResponse
import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.team.exception.NotTeamAdminException
import com.duro.kukie.team.exception.NotTeamMemberException
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import org.springframework.http.ResponseEntity
import java.util.UUID

interface AwsClusterControllerDocs {

    @Operation(
        summary = "AWS 계정 연결 시작",
        description = "AWS 계정 하나를 더 연결할 ExternalId 를 발급하고, 팀 값을 채운 CloudFormation 템플릿을 받는 경로" +
            "(templatePath)와 템플릿 파일을 올릴 콘솔 주소(createStackUrl)를 돌려줍니다. 아직 역할 ARN 을 받지 못한 연결이 있으면 " +
            "그 연결을 그대로 줍니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(NotTeamMemberException::class, NotTeamAdminException::class)
    fun startAwsConnection(userId: UUID, request: StartAwsConnectionRequest): ResponseEntity<AwsConnectionResponse>

    @Operation(
        summary = "AWS 연결 목록",
        description = "팀의 AWS 연결을 만든 순서로 줍니다. 연결 하나가 AWS 계정 하나입니다. 역할 ARN 을 붙여 넣어 연결하면 " +
            "accountId 가 채워집니다. 연결되어 있으면 그 스택을 여는 콘솔 주소(stackConsoleUrl)도 줍니다. " +
            "연결을 해제한 뒤에는 해제 전 스택의 주소·이름과, 그 역할을 맡아 보아 고객이 스택을 지웠는지(stackDeleted)를 줍니다. " +
            "지워진 것을 확인한 뒤에는 다시 연결할 때까지 true 이고, 확인하지 못하면 null 입니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(NotTeamMemberException::class, NotTeamAdminException::class)
    fun getAwsConnections(userId: UUID, teamId: UUID): ResponseEntity<List<AwsConnectionResponse>>

    @Operation(
        summary = "AWS 연결 템플릿 내려받기",
        description = "고객 계정에 Kukie OIDC 공급자와 KukieAccess-<ExternalId> 역할을 만드는 CloudFormation 템플릿(v7)을 " +
            "YAML 파일로 줍니다. 발급자 주소(KukieIssuerUrl)·sub(KukieSubject)·ExternalId 를 이 연결의 값으로 채워 두었습니다. " +
            "쿼리 파라미터 accessLevel(full·limited)을 주면 allowedNamespaces·gpuNodeControl·gpuClusterPattern 과 함께 " +
            "AccessLevel·AllowedNamespaces·GpuNodeControl·GpuClusterPattern 기본값도 채워, 콘솔에서 다시 고르지 않게 합니다. " +
            "콘솔의 \"템플릿 파일 업로드\"로 올립니다. 연결을 끊을 때는 Kukie 에서 먼저 연결을 해제한 뒤(역할이 남아 있을 때 " +
            "access entry 를 지운다) 스택을 지웁니다. 서버에 템플릿이 없으면 503 입니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(
        NotTeamMemberException::class,
        NotTeamAdminException::class,
        AwsConnectionNotStartedException::class,
        AwsTemplateNotReadyException::class,
    )
    fun getAwsAccessTemplate(userId: UUID, connectionId: UUID, options: AwsTemplateOptionsRequest): ResponseEntity<String>

    @Operation(
        summary = "CloudShell 한 줄 연결 명령 만들기",
        description = "고른 권한 레벨·네임스페이스·GPU 값을 담은 1회용 연결 코드(1시간)를 만들고, 고객이 AWS CloudShell 에 붙여 넣을 " +
            "한 줄 명령(command)을 줍니다. 명령은 값을 모두 채운 템플릿을 받아 `aws cloudformation deploy` 로 스택을 만들거나 고친 뒤, " +
            "자기 계정 번호를 공개 API(/aws/install/{code}/complete)로 알려 역할 ARN 붙여 넣기와 같은 연결을 마칩니다. " +
            "화면은 연결 목록을 다시 읽어 연결됐는지 봅니다. 같은 연결에 다시 만들면 앞 코드는 못 씁니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(NotTeamMemberException::class, NotTeamAdminException::class, AwsConnectionNotStartedException::class)
    fun issueAwsInstallCode(userId: UUID, connectionId: UUID, request: IssueAwsInstallCodeRequest): ResponseEntity<AwsInstallCodeResponse>

    @Operation(
        summary = "역할 ARN 으로 AWS 계정 연결",
        description = "스택 출력(Outputs)의 RoleArn·AccessLevel·GpuNodeControl·GpuClusterPattern 을 받습니다(GpuClusterPattern 출력은 " +
            "값을 적었을 때만 있습니다. 없으면 비워 보냅니다). " +
            "역할 이름이 이 연결의 KukieAccess-<ExternalId> 인지 보고, Kukie OIDC 토큰으로 역할을 실제로 맡아 본 뒤 계정을 저장합니다. " +
            "방금 만든 역할은 몇 초 동안 맡을 수 없을 수 있어(AWS_ROLE_NOT_ASSUMABLE) 잠시 뒤 다시 부르면 됩니다. " +
            "다시 만든 스택이면 등록한 EKS 의 access entry 를 다시 붙이고, 이미 연결된 연결이면 바뀐 권한 레벨로 바꿔 붙입니다. " +
            "팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(
        NotTeamMemberException::class,
        NotTeamAdminException::class,
        AwsConnectionNotStartedException::class,
        AwsRoleArnMismatchException::class,
        AwsAccountMismatchException::class,
        AwsAccountAlreadyConnectedException::class,
        AwsRoleNotAssumableException::class,
        AwsOidcUnreachableException::class,
    )
    fun connectAwsRole(userId: UUID, connectionId: UUID, request: ConnectAwsRoleRequest): ResponseEntity<AwsConnectionResponse>

    @Operation(
        summary = "AWS 연결 해제",
        description = "이 연결로 등록한 EKS 마다 Kukie 의 access entry 를 지우고(실패해도 해제는 계속합니다) 연결 상태를 비웁니다. " +
            "다른 AWS 계정의 연결과 클러스터는 그대로입니다. " +
            "Kukie 는 고객 스택을 지울 수 없으므로 고객이 스택을 지울 CloudFormation 콘솔 주소를 돌려줍니다. 등록한 클러스터와 " +
            "ExternalId 는 남아, 같은 스택 이름으로 다시 연결하면 access entry 를 다시 붙입니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(NotTeamMemberException::class, NotTeamAdminException::class, AwsConnectionNotStartedException::class)
    fun disconnectAwsConnection(userId: UUID, connectionId: UUID): ResponseEntity<AwsDisconnectionResponse>

    @Operation(
        summary = "EKS 클러스터 후보 조회",
        description = "고객 계정의 KukieAccess 역할을 맡아 설정된 리전의 EKS 클러스터를 나열합니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiErrorResponses(
        NotTeamMemberException::class,
        NotTeamAdminException::class,
        AwsConnectionNotStartedException::class,
        AwsAccountMismatchException::class,
        AwsRoleNotAssumableException::class,
        EksAccessDeniedException::class,
    )
    fun getEksCandidates(userId: UUID, request: GetEksCandidatesRequest): ResponseEntity<List<EksClusterCandidateResponse>>

    @Operation(
        summary = "EKS 클러스터 등록",
        description = "KukieAccess 역할을 클러스터의 access entry 로 넣고 연결의 권한 레벨(accessLevel)에 맞는 정책을 붙인 뒤 " +
            "클러스터를 등록합니다. full 은 AmazonEKSClusterAdminPolicy(클러스터 전체), limited 는 고른 namespace 에 " +
            "AmazonEKSEditPolicy 입니다. namespace 가 클러스터에 없으면 붙인 권한을 거두고 400 입니다(확인하지 못하면 등록합니다). " +
            "붙인 권한이 아직 퍼지지 않아 확인하지 못했으면 권한을 남긴 채 409 이니, 잠시 뒤 같은 요청을 다시 보내세요. " +
            "자격증명은 저장하지 않고 연결할 때마다 토큰을 새로 만듭니다. 팀 관리자만 할 수 있습니다.",
    )
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiErrorResponses(
        NotTeamMemberException::class,
        NotTeamAdminException::class,
        AwsRegionNotSupportedException::class,
        InvalidNamespaceException::class,
        AwsConnectionNotStartedException::class,
        AwsAccountMismatchException::class,
        AwsRoleNotAssumableException::class,
        EksClusterNotFoundException::class,
        EksClusterNotReadyException::class,
        EksAccessEntryDisabledException::class,
        EksEndpointRejectedException::class,
        EksAccessDeniedException::class,
        EksNamespaceNotAllowedException::class,
        NamespaceNotFoundException::class,
        NamespaceGrantPendingException::class,
        ClusterNameTakenException::class,
    )
    fun registerEksCluster(userId: UUID, request: RegisterEksClusterRequest): ResponseEntity<ClusterResponse>
}

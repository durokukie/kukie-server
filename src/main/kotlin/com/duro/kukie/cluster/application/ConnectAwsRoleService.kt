package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.port.`in`.ConnectAwsRoleCommand
import com.duro.kukie.cluster.application.port.out.AwsTarget
import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.application.port.out.EksAccessGateway
import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.AwsConnection
import com.duro.kukie.cluster.domain.AwsConnectionRepository
import com.duro.kukie.cluster.domain.Cluster
import com.duro.kukie.cluster.domain.ClusterProvider
import com.duro.kukie.cluster.domain.ClusterRepository
import com.duro.kukie.cluster.domain.GpuClusterPattern
import com.duro.kukie.cluster.exception.AwsAccountAlreadyConnectedException
import com.duro.kukie.cluster.exception.AwsAccountMismatchException
import com.duro.kukie.cluster.exception.AwsRoleArnMismatchException
import com.duro.kukie.cluster.presentation.dto.response.AwsConnectionResponse
import com.duro.kukie.global.config.properties.ClusterAwsProperties
import com.duro.kukie.global.util.logger
import com.duro.kukie.global.util.utcNow
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.LocalDateTime

/**
 * 템플릿 v7 스택의 출력 RoleArn 을 붙여 넣으면 그 역할을 Kukie OIDC 토큰으로 실제로 맡아 본 뒤에만 계정을 저장한다.
 * 역할 이름이 이 연결의 KukieAccess-<ExternalId> 여야 하고, 신뢰 조건(sub = kukie:team:<팀 ID>)은 AWS 가 확인한다.
 * 방금 만든 역할은 IAM 에 퍼지기 전이라 몇 초 동안 AWS_ROLE_NOT_ASSUMABLE 일 수 있다 — 화면이 다시 부르면 된다.
 *
 * AWS 를 부르는 동안 DB 연결을 쥐지 않게 트랜잭션을 걸지 않는다(저장은 save 한 번).
 */
@Service
class ConnectAwsRoleService(
    private val awsConnectionRepository: AwsConnectionRepository,
    private val clusterPermission: ClusterPermission,
    private val eksAccessGateway: EksAccessGateway,
    private val clusterAwsProperties: ClusterAwsProperties,
    private val clusterRepository: ClusterRepository,
    private val credentialCipher: CredentialCipher,
) {

    private val log = logger()
    private val clock: Clock = Clock.systemDefaultZone()

    operator fun invoke(command: ConnectAwsRoleCommand): AwsConnectionResponse {
        val connection = clusterPermission.requireWritableAwsConnection(command.connectionId, command.userId)
        val accountId = accountOf(command.roleArn.trim(), connection.externalId) ?: throw AwsRoleArnMismatchException()
        // 해제한 연결은 같은 계정으로만 다시 연결한다(다른 계정은 [계정 추가] 로 새 ExternalId 를 받는다)
        val linkedAccount = connection.accountId ?: connection.lastAccountId
        if (linkedAccount != null && linkedAccount != accountId) throw AwsAccountMismatchException()
        if (awsConnectionRepository.existsByTeamIdAndAccountIdAndIdNot(connection.teamId, accountId, connection.id)) {
            throw AwsAccountAlreadyConnectedException()
        }
        eksAccessGateway.verify(AwsTarget(accountId = accountId, externalId = connection.externalId))

        // 이미 연결된 연결에 다시 붙여 넣으면 스택 업데이트(레벨 변경)이고, 아니면 새로 만든(또는 지웠다 다시 만든) 스택이다
        val wasConnected = connection.connected
        connection.connect(
            accountId,
            LocalDateTime.now(clock),
            stackId = null,
            accessLevel = command.accessLevel,
            gpuNodeControl = command.gpuNodeControl,
            gpuClusterPattern = GpuClusterPattern.parse(command.gpuClusterPattern?.takeIf { it.isNotBlank() }),
        )
        try {
            awsConnectionRepository.save(connection)
        } catch (_: DataIntegrityViolationException) {
            // 같은 계정의 다른 연결과 동시에 들어와 (team_id, account_id) unique 에 걸렸다
            throw AwsAccountAlreadyConnectedException()
        }
        if (wasConnected) changeAccessLevel(connection, accountId) else reattachEksAccess(connection, accountId)
        return AwsConnectionResponse.of(connection, clusterAwsProperties, stackDeleted = null)
    }

    /**
     * 스택을 다시 만든 경우다 — Kukie 에서 연결을 해제했든, 고객이 콘솔에서 스택을 바로 지웠든. 이 팀이 그 계정으로
     * 등록해 둔 EKS 마다 access entry 를 지웠다가 연결의 레벨로 다시 붙인다. 옛 entry 는 지워진 역할의 고유 ID 에 묶여 있어
     * 같은 이름의 새 역할을 EKS 가 받아 주지 않을 수 있는데, registerSelf 는 이미 있는 entry 를 그대로 두기 때문이다
     * (새 역할도 자기 entry 는 지울 수 있다). 같은 EKS 의 namespace 는 registerSelf 가 합친다.
     *
     * 못 붙여도 연결은 성공으로 둔다 — 그 클러스터는 연결할 때 오류가 나고, 지우고 다시 등록하면 된다.
     */
    private fun reattachEksAccess(connection: AwsConnection, accountId: String) {
        val accessLevel = connection.accessLevel
        for ((credential, clusters) in eksClustersOf(connection, accountId)) {
            applyAccessLevel(credential, clusters, accessLevel) {
                removeOldEntry(credential, accessLevel)
                for (namespace in clusters.map { it.defaultNamespace }.distinct()) {
                    eksAccessGateway.registerSelf(credential.target, credential.region, credential.clusterName, namespace, accessLevel)
                }
            }
        }
    }

    /** 연결 해제가 이미 지웠으면 템플릿 조건 때문에 거부된다(entry 가 없으면 eks:principalArn 값이 없다). 그래도 다시 붙여야 하므로 넘어간다. */
    private fun removeOldEntry(credential: EksCredential, accessLevel: AccessLevel) {
        try {
            eksAccessGateway.unregisterSelf(credential.target, credential.region, credential.clusterName, emptySet(), accessLevel)
        } catch (exception: RuntimeException) {
            log.warn(
                "옛 access entry 를 지우지 못했지만 다시 붙입니다: region={} cluster={} reason={}",
                credential.region,
                credential.clusterName,
                exception.javaClass.simpleName,
            )
        }
    }

    /**
     * 스택 업데이트로 AccessLevel 이 바뀌었으면 그 계정에 등록된 EKS 마다 정책을 바꿔 붙인다. 레벨이 그대로여도 지난번에
     * 못 바꾼 EKS 는 다시 해 본다. 한 EKS 가 실패해도 나머지는 계속한다.
     */
    private fun changeAccessLevel(connection: AwsConnection, accountId: String) {
        val accessLevel = connection.accessLevel
        for ((credential, clusters) in eksClustersOf(connection, accountId)) {
            if (clusters.all { it.accessLevel == accessLevel && it.accessLevelFailedAt == null }) continue
            applyAccessLevel(credential, clusters, accessLevel) {
                val namespaces = clusters.map { it.defaultNamespace }.toSet()
                eksAccessGateway.changeAccessLevel(credential.target, credential.region, credential.clusterName, namespaces, accessLevel)
            }
        }
    }

    /** 붙이기에 성공하면 그 EKS 의 클러스터들에 레벨을 적고, 실패하면 실패한 때를 남긴다(레벨은 그대로). */
    private fun applyAccessLevel(
        credential: EksCredential,
        clusters: List<Cluster>,
        accessLevel: AccessLevel,
        attach: () -> Unit,
    ) {
        val ids = clusters.map { it.id }
        try {
            attach()
        } catch (exception: RuntimeException) {
            log.warn(
                "EKS 에 권한 레벨을 붙이지 못했습니다: region={} cluster={} level={} reason={}",
                credential.region,
                credential.clusterName,
                accessLevel.value,
                exception.javaClass.simpleName,
            )
            clusterRepository.markAccessLevelFailed(ids, utcNow())
            return
        }
        clusterRepository.recordAccessLevel(ids, accessLevel)
    }

    /** 이 연결(계정·ExternalId)로 등록한 팀의 EKS 클러스터를 EKS 하나씩 묶는다. */
    private fun eksClustersOf(connection: AwsConnection, accountId: String): Map<EksCredential, List<Cluster>> =
        clusterRepository.findAllByTeamIdAndProvider(connection.teamId, ClusterProvider.EKS)
            .mapNotNull { cluster ->
                try {
                    EksCredential.from(credentialCipher.decrypt(cluster.credential)) to cluster
                } catch (exception: RuntimeException) {
                    log.warn("EKS 클러스터 연결 정보를 읽지 못했습니다: cluster={} reason={}", cluster.id, exception.javaClass.simpleName)
                    null
                }
            }
            .filter { (credential, _) -> credential.accountId == accountId && credential.externalId == connection.externalId }
            // 계정·ExternalId·리전·클러스터 이름이 같으면 같은 EKS 다(DeleteClusterService.sameEks 와 같은 기준)
            .groupBy({ it.first }, { it.second })

    /** 역할 ARN 이 이 ExternalId 의 KukieAccess 역할일 때만 그 계정 번호. */
    private fun accountOf(roleArn: String, externalId: String): String? {
        val match = ROLE_ARN.matchEntire(roleArn) ?: return null
        val (accountId, roleName) = match.destructured
        return accountId.takeIf { roleName == clusterAwsProperties.roleNamePrefix + externalId }
    }

    companion object {
        // 경로가 붙은 역할(role/path/name)은 템플릿이 만들지 않으므로 받지 않는다
        private val ROLE_ARN = Regex("arn:aws:iam::(\\d{12}):role/([\\w+=,.@-]+)")
    }
}

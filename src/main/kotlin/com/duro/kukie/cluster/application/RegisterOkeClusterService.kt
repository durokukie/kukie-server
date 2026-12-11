package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.port.`in`.RegisterOkeClusterCommand
import com.duro.kukie.cluster.application.port.out.ApiServerAddressChecker
import com.duro.kukie.cluster.application.port.out.ApiServerProbe
import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.application.port.out.OciAccessGateway
import com.duro.kukie.cluster.application.port.out.ParsedKubeconfig
import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.Cluster
import com.duro.kukie.cluster.domain.ClusterProvider
import com.duro.kukie.cluster.domain.ClusterRepository
import com.duro.kukie.cluster.domain.NamespaceName
import com.duro.kukie.cluster.domain.requireNotRegistered
import com.duro.kukie.cluster.domain.saveAndFlushOrThrowTaken
import com.duro.kukie.cluster.exception.ClusterNameTakenException
import com.duro.kukie.cluster.exception.ClusterTokenRejectedException
import com.duro.kukie.cluster.exception.InvalidNamespaceException
import com.duro.kukie.cluster.exception.OkeAccessPendingException
import com.duro.kukie.cluster.exception.OkeEndpointRejectedException
import com.duro.kukie.cluster.exception.OkeRegionNotSubscribedException
import com.duro.kukie.cluster.presentation.dto.response.ClusterResponse
import org.springframework.stereotype.Service

/**
 * Oracle 계정 연결로 OKE 를 등록한다. 쿠버네티스 쪽에 따로 만드는 것은 없다 — Kukie 그룹의 IAM 정책(manage clusters)이 곧
 * 클러스터 관리자 권한이고, Kukie 는 요청마다 세션 키로 서명한 짧은 토큰을 쓴다. 저장하기 전에 그 토큰으로 기본 namespace 를
 * 실제로 읽어 본다 — 접근 허용 IP 목록에 막혔으면 등록하지 않고 그 까닭을 준다.
 *
 * OCI 와 클러스터를 부르는 동안 DB 연결을 쥐지 않게 트랜잭션을 걸지 않는다.
 */
@Service
class RegisterOkeClusterService(
    private val clusterRepository: ClusterRepository,
    private val clusterPermission: ClusterPermission,
    private val ociConnections: OciConnections,
    private val ociAccessGateway: OciAccessGateway,
    private val apiServerAddressChecker: ApiServerAddressChecker,
    private val apiServerProbe: ApiServerProbe,
    private val credentialCipher: CredentialCipher,
) {

    operator fun invoke(command: RegisterOkeClusterCommand): ClusterResponse {
        val connection = clusterPermission.requireWritableOciConnection(command.connectionId, command.userId)
        if (command.region !in connection.regionList) throw OkeRegionNotSubscribedException()
        if (!NamespaceName.isAllowed(command.namespace)) throw InvalidNamespaceException()
        if (clusterRepository.existsByTeamIdAndName(connection.teamId, command.name)) throw ClusterNameTakenException()
        val target = ociConnections.targetOf(connection)

        val endpoint = ociAccessGateway.describeCluster(target, command.region, command.clusterId)
        apiServerAddressChecker.rejectionOf(endpoint.apiServer)?.let { throw OkeEndpointRejectedException(it) }
        clusterRepository.requireNotRegistered(connection.teamId, endpoint.apiServer, command.namespace)
        val token = ociAccessGateway.issueToken(target, command.region, command.clusterId)
        try {
            apiServerProbe.check(
                ParsedKubeconfig(
                    contextName = endpoint.name,
                    apiServer = endpoint.apiServer,
                    caData = endpoint.caData,
                    namespace = command.namespace,
                    credential = mapOf(TOKEN to token),
                    insecure = false,
                ),
                command.namespace,
            )
        } catch (_: ClusterTokenRejectedException) {
            // 정책을 방금 만들었거나 고쳤으면 OKE 가 그 권한을 보기까지 조금 걸린다
            throw OkeAccessPendingException()
        }

        val credential = OkeCredential(tenancyId = connection.tenancyId, region = command.region, clusterId = command.clusterId)
        val cluster = clusterRepository.saveAndFlushOrThrowTaken(
            Cluster(
                teamId = connection.teamId,
                registeredBy = command.userId,
                name = command.name,
                apiServer = endpoint.apiServer,
                caData = endpoint.caData,
                insecure = false,
                credential = credentialCipher.encrypt(credential.toMap()),
                contextName = endpoint.name.ifEmpty { command.clusterId }.take(CONTEXT_MAX),
                defaultNamespace = command.namespace,
                fingerprint = Cluster.fingerprintOf(endpoint.apiServer, endpoint.caData),
                provider = ClusterProvider.OKE,
                accessLevel = AccessLevel.FULL,
            ),
        )
        return ClusterResponse.from(cluster)
    }

    private companion object {
        const val TOKEN = "token"
        const val CONTEXT_MAX = 200
    }
}

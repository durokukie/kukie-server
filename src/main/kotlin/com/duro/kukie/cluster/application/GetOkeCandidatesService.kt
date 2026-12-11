package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.application.port.out.OciAccessGateway
import com.duro.kukie.cluster.domain.ClusterProvider
import com.duro.kukie.cluster.domain.ClusterRepository
import com.duro.kukie.cluster.presentation.dto.response.OkeClusterCandidateResponse
import com.duro.kukie.global.util.logger
import org.springframework.stereotype.Service
import java.util.UUID

/** 연결한 Oracle 테넌시의 범위 안에서 등록할 수 있는 OKE. OCI 를 부르는 동안 DB 연결을 쥐지 않게 트랜잭션을 걸지 않는다. */
@Service
class GetOkeCandidatesService(
    private val clusterPermission: ClusterPermission,
    private val ociConnections: OciConnections,
    private val ociAccessGateway: OciAccessGateway,
    private val clusterRepository: ClusterRepository,
    private val credentialCipher: CredentialCipher,
) {

    private val log = logger()

    operator fun invoke(connectionId: UUID, userId: UUID): List<OkeClusterCandidateResponse> {
        val connection = clusterPermission.requireWritableOciConnection(connectionId, userId)
        val candidates = ociAccessGateway.listClusters(ociConnections.targetOf(connection))
        val registered = clusterRepository.findAllByTeamIdAndProvider(connection.teamId, ClusterProvider.OKE).mapNotNull { cluster ->
            try {
                OkeCredential.from(credentialCipher.decrypt(cluster.credential)).clusterId to cluster.name
            } catch (exception: RuntimeException) {
                log.warn("OKE 클러스터 연결 정보를 읽지 못했습니다: cluster={} reason={}", cluster.id, exception.javaClass.simpleName)
                null
            }
        }.groupBy({ it.first }, { it.second })
        return candidates.map { OkeClusterCandidateResponse.of(it, registered[it.id].orEmpty()) }
    }
}

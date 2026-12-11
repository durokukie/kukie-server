package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.application.port.out.OciAccessGateway
import com.duro.kukie.cluster.application.port.out.OciTarget
import com.duro.kukie.cluster.domain.Cluster
import com.duro.kukie.cluster.domain.OciConnection
import com.duro.kukie.cluster.domain.OciConnectionRepository
import com.duro.kukie.cluster.exception.OciConnectionMissingException
import org.springframework.stereotype.Component
import java.util.UUID

/** Oracle 계정 연결을 OCI 에 들어갈 대상으로 바꾸고, 등록한 OKE 의 쿠버네티스 토큰을 만든다. */
@Component
class OciConnections(
    private val ociConnectionRepository: OciConnectionRepository,
    private val ociAccessGateway: OciAccessGateway,
    private val credentialCipher: CredentialCipher,
) {

    fun targetOf(connection: OciConnection): OciTarget = OciTarget(
        teamId = connection.teamId,
        tenancyId = connection.tenancyId,
        homeRegion = connection.homeRegion,
        regions = connection.regionList,
        domainUrl = connection.domainUrl,
        compartmentId = connection.compartmentId,
        clientId = connection.clientId,
        clientSecret = credentialCipher.decrypt(connection.clientSecret).getValue(CLIENT_SECRET),
    )

    fun encryptSecret(clientSecret: String): String = credentialCipher.encrypt(mapOf(CLIENT_SECRET to clientSecret))

    /** OKE 클러스터의 쿠버네티스 토큰. 연결을 해제했으면 OciConnectionMissingException 이다. */
    fun issueToken(cluster: Cluster, stored: Map<String, String>): String {
        val credential = OkeCredential.from(stored)
        val connection = connectionOf(cluster.teamId, credential.tenancyId)
        return ociAccessGateway.issueToken(targetOf(connection), credential.region, credential.clusterId)
    }

    fun connectionOf(teamId: UUID, tenancyId: String): OciConnection =
        ociConnectionRepository.findByTeamIdAndTenancyId(teamId, tenancyId) ?: throw OciConnectionMissingException()

    companion object {
        private const val CLIENT_SECRET = "clientSecret"

        /** 고객 테넌시에 만드는 사용자·그룹·정책·앱·신뢰 설정의 이름. 팀 ID(UUIDv7)의 난수 쪽 끝 12자리를 쓴다. */
        fun resourceName(teamId: UUID): String = "kukie-" + teamId.toString().replace("-", "").takeLast(12)
    }
}

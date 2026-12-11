package com.duro.kukie.cluster.application.port.out

import java.util.UUID

/**
 * Kukie 가 들어갈 고객 OCI 테넌시. [teamId] 의 OIDC 토큰을 [clientId]·[clientSecret] 으로 [domainUrl] 에서 맞바꾼다.
 * secret 이 toString 으로 로그에 새지 않게 data class 로 두지 않는다.
 */
class OciTarget(
    val teamId: UUID,
    val tenancyId: String,
    val homeRegion: String,
    val regions: List<String>,
    val domainUrl: String,
    val compartmentId: String,
    val clientId: String,
    val clientSecret: String,
) {
    override fun toString(): String = "OciTarget(tenancy=$tenancyId, domain=$domainUrl)"
}

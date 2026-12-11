package com.duro.kukie.cluster.oidc

import com.duro.kukie.cluster.application.port.out.AwsTarget
import com.duro.kukie.cluster.application.port.out.WebIdentityTokenSource
import com.duro.kukie.cluster.domain.AwsConnectionRepository
import com.duro.kukie.cluster.exception.AwsRoleNotAssumableException
import org.springframework.stereotype.Component

/** 고객 역할의 신뢰 조건(sub = kukie:team:<팀 ID>)이 팀에 묶여 있으므로, ExternalId 를 발급한 팀의 토큰만 만든다. */
@Component
class ConnectionWebIdentityTokenSource(
    private val awsConnectionRepository: AwsConnectionRepository,
    private val kukieOidcIssuer: KukieOidcIssuer,
) : WebIdentityTokenSource {

    override fun tokenFor(target: AwsTarget): String {
        val connection = awsConnectionRepository.findByExternalId(target.externalId) ?: throw AwsRoleNotAssumableException()
        return kukieOidcIssuer.issue(connection.teamId)
    }
}

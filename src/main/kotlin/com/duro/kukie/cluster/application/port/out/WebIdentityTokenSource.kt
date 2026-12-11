package com.duro.kukie.cluster.application.port.out

/**
 * 고객 역할을 맡을 때 STS 에 내는 Kukie OIDC 토큰. ExternalId 로 연결을 찾아 그 팀의 토큰을 만든다.
 * 그 ExternalId 의 연결이 없으면(팀을 지웠다) AwsRoleNotAssumableException.
 */
fun interface WebIdentityTokenSource {
    fun tokenFor(target: AwsTarget): String
}

package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.AwsConnection
import com.duro.kukie.cluster.domain.AwsStackOptions
import com.duro.kukie.cluster.exception.AwsTemplateNotReadyException
import com.duro.kukie.cluster.oidc.KukieOidcIssuer
import com.duro.kukie.global.config.properties.ClusterAwsProperties
import com.duro.kukie.global.util.logger
import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Component

/**
 * KukieAccess 템플릿 v7 에 연결의 발급자 주소·sub·ExternalId 와, 고객이 고른 값이 있으면 그 값까지 기본값으로 채운다.
 * 템플릿 본문은 kukie-infra 가 만들고 이 서버에는 사본을 둔다(cluster.aws.template-location).
 * 파일 내려받기(팀 관리자)와 CloudShell 한 줄(연결 코드)이 함께 쓴다.
 */
@Component
class AwsAccessTemplateRenderer(
    private val kukieOidcIssuer: KukieOidcIssuer,
    clusterAwsProperties: ClusterAwsProperties,
    resourceLoader: ResourceLoader,
) {

    private val log = logger()
    private val template: String? = resourceLoader.getResource(clusterAwsProperties.templateLocation).let { resource ->
        if (resource.exists()) {
            resource.getContentAsString(Charsets.UTF_8)
        } else {
            log.warn("AWS 연결 템플릿이 없어 내려받기를 끕니다: {}", clusterAwsProperties.templateLocation)
            null
        }
    }

    /** 템플릿이 없거나 채우지 못하면 AwsTemplateNotReadyException. */
    fun render(connection: AwsConnection, options: AwsStackOptions?): String {
        val body = template ?: throw AwsTemplateNotReadyException()
        val defaults = buildMap {
            put(AwsAccessTemplate.ISSUER_URL, kukieOidcIssuer.issuer(connection.teamId))
            put(AwsAccessTemplate.SUBJECT, kukieOidcIssuer.subject(connection.teamId))
            put(AwsAccessTemplate.EXTERNAL_ID, connection.externalId)
            if (options != null) {
                put(AwsAccessTemplate.ACCESS_LEVEL, options.accessLevel.value)
                put(AwsAccessTemplate.ALLOWED_NAMESPACES, options.allowedNamespaces)
                put(AwsAccessTemplate.GPU_NODE_CONTROL, options.gpuNodeControl.toString())
                put(AwsAccessTemplate.GPU_CLUSTER_PATTERN, options.gpuClusterPattern.orEmpty())
            }
        }
        return try {
            AwsAccessTemplate.fill(body, defaults)
        } catch (exception: IllegalArgumentException) {
            log.warn("AWS 연결 템플릿에 팀 값을 채우지 못했습니다: reason={}", exception.message)
            throw AwsTemplateNotReadyException()
        }
    }
}

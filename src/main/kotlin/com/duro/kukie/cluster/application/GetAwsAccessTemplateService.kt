package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.exception.AwsTemplateNotReadyException
import com.duro.kukie.cluster.oidc.KukieOidcIssuer
import com.duro.kukie.global.config.properties.ClusterAwsProperties
import com.duro.kukie.global.util.logger
import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * 고객이 CloudFormation 콘솔의 "템플릿 파일 업로드"로 올릴 KukieAccess 템플릿 v7. 이 연결의 발급자 주소·sub·ExternalId 를
 * 기본값으로 채운다. 템플릿 본문은 kukie-infra 가 만들고 이 서버에는 사본을 둔다(cluster.aws.template-location).
 */
@Service
class GetAwsAccessTemplateService(
    private val clusterPermission: ClusterPermission,
    private val clusterAwsProperties: ClusterAwsProperties,
    private val kukieOidcIssuer: KukieOidcIssuer,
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

    operator fun invoke(connectionId: UUID, userId: UUID): AwsAccessTemplateFile {
        val connection = clusterPermission.requireWritableAwsConnection(connectionId, userId)
        val body = template ?: throw AwsTemplateNotReadyException()
        val filled = try {
            AwsAccessTemplate.fill(
                body,
                mapOf(
                    AwsAccessTemplate.ISSUER_URL to kukieOidcIssuer.issuer(connection.teamId),
                    AwsAccessTemplate.SUBJECT to kukieOidcIssuer.subject(connection.teamId),
                    AwsAccessTemplate.EXTERNAL_ID to connection.externalId,
                ),
            )
        } catch (exception: IllegalArgumentException) {
            log.warn("AWS 연결 템플릿에 팀 값을 채우지 못했습니다: reason={}", exception.message)
            throw AwsTemplateNotReadyException()
        }
        return AwsAccessTemplateFile(
            fileName = "${clusterAwsProperties.stackNameFor(connection.externalId)}.yaml",
            body = filled,
        )
    }
}

data class AwsAccessTemplateFile(
    val fileName: String,
    val body: String,
)

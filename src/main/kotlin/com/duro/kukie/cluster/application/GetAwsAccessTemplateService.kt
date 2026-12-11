package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.AwsStackOptions
import com.duro.kukie.global.config.properties.ClusterAwsProperties
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * 고객이 CloudFormation 콘솔의 "템플릿 파일 업로드"로 올릴 KukieAccess 템플릿 v7. 이 연결의 발급자 주소·sub·ExternalId 를
 * 기본값으로 채우고, 화면에서 고른 값([options])을 받았으면 권한 레벨·네임스페이스·GPU 도 기본값으로 채운다.
 */
@Service
class GetAwsAccessTemplateService(
    private val clusterPermission: ClusterPermission,
    private val clusterAwsProperties: ClusterAwsProperties,
    private val awsAccessTemplateRenderer: AwsAccessTemplateRenderer,
) {

    operator fun invoke(connectionId: UUID, userId: UUID, options: AwsStackOptions?): AwsAccessTemplateFile {
        val connection = clusterPermission.requireWritableAwsConnection(connectionId, userId)
        return AwsAccessTemplateFile(
            fileName = "${clusterAwsProperties.stackNameFor(connection.externalId)}.yaml",
            body = awsAccessTemplateRenderer.render(connection, options),
        )
    }
}

data class AwsAccessTemplateFile(
    val fileName: String,
    val body: String,
)

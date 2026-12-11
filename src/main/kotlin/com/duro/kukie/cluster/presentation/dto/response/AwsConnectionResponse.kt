package com.duro.kukie.cluster.presentation.dto.response

import com.duro.kukie.cluster.application.StackConsoleUrl
import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.AwsConnection
import com.duro.kukie.global.config.properties.ClusterAwsProperties
import java.util.UUID

/** AWS 계정 하나와의 연결. accountId 가 있으면 연결됨, lastAccountId 만 있으면 해제됨, 둘 다 없으면 역할 ARN 을 기다리는 중이다. */
data class AwsConnectionResponse(
    val id: UUID,
    val externalId: String,
    /** 역할을 맡아 확인한 계정. 아직이면(또는 연결을 해제했으면) null. */
    val accountId: String?,
    /** 연결을 해제하기 전 계정. 해제한 적이 없거나 다시 연결했으면 null. */
    val lastAccountId: String?,
    /** 역할 ARN 과 함께 받은 권한 레벨(full·limited). 연결되어 있지 않으면 null. */
    val accessLevel: AccessLevel?,
    /** 팀 값을 채운 CloudFormation 템플릿을 받는 API 경로. 고객은 이 파일을 콘솔의 "템플릿 파일 업로드"로 올린다. */
    val templatePath: String,
    /** 템플릿 파일을 올려 스택을 만드는 CloudFormation 콘솔 화면. */
    val createStackUrl: String,
    /** 스택 이름. 이 이름으로 만들어야 연결 해제 때 지울 스택을 콘솔에서 찾아 준다. */
    val stackName: String,
    /** 연결한(또는 해제한 뒤 지울) 스택을 이름으로 거른 CloudFormation 콘솔 주소. 연결한 적이 없으면 null. */
    val stackConsoleUrl: String?,
    /**
     * 연결을 해제한 뒤 고객이 스택을 지웠는지. 역할을 맡아 보고 판단한다. 연결되어 있거나, 해제한 적이 없거나,
     * 확인하지 못했으면 null.
     */
    val stackDeleted: Boolean?,
) {
    companion object {
        fun of(connection: AwsConnection, properties: ClusterAwsProperties, stackDeleted: Boolean?): AwsConnectionResponse {
            val stackName = properties.stackNameFor(connection.externalId)
            val stackConsoleUrl = when {
                connection.connected -> StackConsoleUrl.of(connection.stackId, stackName, properties.consoleRegion)
                connection.lastAccountId != null ->
                    StackConsoleUrl.of(connection.lastStackId, stackName, properties.consoleRegion)
                else -> null
            }
            return AwsConnectionResponse(
                id = connection.id,
                externalId = connection.externalId,
                accountId = connection.accountId,
                lastAccountId = connection.lastAccountId,
                accessLevel = connection.accessLevel.takeIf { connection.connected },
                templatePath = "/clusters/aws/connections/${connection.id}/template",
                createStackUrl = properties.createStackUrl(),
                stackName = stackName,
                stackConsoleUrl = stackConsoleUrl,
                stackDeleted = stackDeleted,
            )
        }
    }
}

package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.AwsInstallCodes.findOrThrow
import com.duro.kukie.cluster.application.port.`in`.ConnectAwsRoleCommand
import com.duro.kukie.cluster.domain.AwsConnectionRepository
import com.duro.kukie.cluster.domain.AwsInstallCodeRepository
import com.duro.kukie.cluster.exception.AwsInstallCodeNotFoundException
import com.duro.kukie.cluster.exception.AwsInstallTooManyAttemptsException
import com.duro.kukie.global.config.properties.ClusterAwsProperties
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service

/**
 * CloudShell 한 줄의 마지막 단계. 스택을 만든 계정 번호로 이 연결의 역할 ARN(arn:aws:iam::<계정>:role/KukieAccess-<ExternalId>)을
 * 만들고, 코드를 만든 팀 관리자의 이름으로 역할 붙여 넣기([ConnectAwsRoleService])와 똑같이 연결한다 — 역할을 맡아 보고,
 * 저장하고, 등록한 EKS 의 access entry 를 다시 붙이거나 레벨을 바꾼다. 그 관리자가 더는 관리자가 아니면 거절된다.
 * 성공하면 코드를 지운다. 실패하면 코드는 남아 같은 명령을 다시 돌릴 수 있다.
 */
@Service
class CompleteAwsInstallService(
    private val awsInstallCodeRepository: AwsInstallCodeRepository,
    private val awsConnectionRepository: AwsConnectionRepository,
    private val clusterAwsProperties: ClusterAwsProperties,
    private val connectAwsRoleService: ConnectAwsRoleService,
) {

    operator fun invoke(code: String, accountId: String): String {
        val ticket = awsInstallCodeRepository.findOrThrow(code)
        val codeHash = AwsInstallCodes.hash(code)
        // 시도마다 고객 계정의 STS 를 부르므로 한 코드로 끝없이 부르지 못하게 한다
        if (awsInstallCodeRepository.countAttempt(codeHash, AwsInstallCodes.TTL) > AwsInstallCodes.MAX_ATTEMPTS) {
            throw AwsInstallTooManyAttemptsException()
        }
        val connection = awsConnectionRepository.findByIdOrNull(ticket.connectionId) ?: throw AwsInstallCodeNotFoundException()
        val roleArn = "arn:aws:iam::$accountId:role/${clusterAwsProperties.roleNamePrefix}${connection.externalId}"
        connectAwsRoleService(
            ConnectAwsRoleCommand(
                userId = ticket.issuedBy,
                connectionId = connection.id,
                roleArn = roleArn,
                accessLevel = ticket.options.accessLevel,
                gpuNodeControl = ticket.options.gpuNodeControl,
                gpuClusterPattern = ticket.options.gpuClusterPattern,
            ),
        )
        awsInstallCodeRepository.delete(codeHash, connection.id)
        return "Kukie: AWS 계정 $accountId 을(를) 연결했습니다. Kukie 화면으로 돌아가 EKS 클러스터를 고르세요."
    }
}

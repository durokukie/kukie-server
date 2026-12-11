package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.AwsInstallCodes.findOrThrow
import com.duro.kukie.cluster.domain.AwsConnectionRepository
import com.duro.kukie.cluster.domain.AwsInstallCodeRepository
import com.duro.kukie.cluster.exception.AwsInstallCodeNotFoundException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service

/**
 * CloudShell 한 줄이 받는 템플릿 v7. 로그인 없이 연결 코드로만 열고, 발급자 주소·sub·ExternalId 에 더해 코드에 담긴
 * 권한 레벨·네임스페이스·GPU 값까지 기본값으로 채워 `aws cloudformation deploy` 가 파라미터 없이 돌게 한다.
 * 코드는 쓰지 않는다(연결을 마칠 때 쓴다).
 */
@Service
class GetAwsInstallTemplateService(
    private val awsInstallCodeRepository: AwsInstallCodeRepository,
    private val awsConnectionRepository: AwsConnectionRepository,
    private val awsAccessTemplateRenderer: AwsAccessTemplateRenderer,
) {

    operator fun invoke(code: String): String {
        val ticket = awsInstallCodeRepository.findOrThrow(code)
        val connection = awsConnectionRepository.findByIdOrNull(ticket.connectionId) ?: throw AwsInstallCodeNotFoundException()
        return awsAccessTemplateRenderer.render(connection, ticket.options)
    }
}

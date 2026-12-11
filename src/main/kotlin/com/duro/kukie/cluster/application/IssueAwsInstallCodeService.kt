package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.port.`in`.IssueAwsInstallCodeCommand
import com.duro.kukie.cluster.domain.AwsInstallCodeRepository
import com.duro.kukie.cluster.domain.AwsInstallTicket
import com.duro.kukie.cluster.presentation.dto.response.AwsInstallCodeResponse
import com.duro.kukie.global.config.properties.ClusterAwsProperties
import com.duro.kukie.global.config.properties.WebAppProperties
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant

/**
 * 팀 관리자가 고른 권한 레벨·네임스페이스·GPU 값을 담은 1회용 연결 코드를 만들고, 고객이 AWS CloudShell 에 붙여 넣을
 * 한 줄 명령을 돌려준다. 명령은 (1) 값을 모두 채운 템플릿을 받고 (2) `aws cloudformation deploy` 로 스택을 만들거나 고치고
 * (3) 자기 계정 번호를 Kukie 에 알려 역할 붙여 넣기와 같은 연결을 마친다. 같은 연결에 다시 만들면 앞 코드는 못 쓴다.
 */
@Service
class IssueAwsInstallCodeService(
    private val clusterPermission: ClusterPermission,
    private val awsInstallCodeRepository: AwsInstallCodeRepository,
    private val clusterAwsProperties: ClusterAwsProperties,
    private val webAppProperties: WebAppProperties,
) {

    private val clock: Clock = Clock.systemUTC()

    operator fun invoke(command: IssueAwsInstallCodeCommand): AwsInstallCodeResponse {
        val connection = clusterPermission.requireWritableAwsConnection(command.connectionId, command.userId)
        val code = AwsInstallCodes.newCode()
        awsInstallCodeRepository.replace(
            AwsInstallCodes.hash(code),
            AwsInstallTicket(connectionId = connection.id, issuedBy = command.userId, options = command.options),
            AwsInstallCodes.TTL,
        )
        val stackName = clusterAwsProperties.stackNameFor(connection.externalId)
        val region = clusterAwsProperties.consoleRegion
        return AwsInstallCodeResponse(
            code = code,
            command = shellCommand(code, stackName, region),
            expiresAt = Instant.now(clock).plus(AwsInstallCodes.TTL),
            cloudShellUrl = "https://$region.console.aws.amazon.com/cloudshell/home?region=$region",
            stackName = stackName,
        )
    }

    /**
     * CloudShell(bash, AWS CLI v2, curl) 한 줄. 넣는 값(주소·코드·스택 이름·리전)은 모두 셸이 특별히 읽는 글자가 없다.
     * - 스택이 이미 있으면 deploy 가 고친다(다시 연결·레벨 변경). 바뀐 것이 없어도 실패하지 않게 한다.
     * - 방금 만든 역할은 IAM 에 퍼지기 전 몇 초 동안 맡을 수 없다. 서버가 그때 503 을 주고 curl 이 5초마다 다시 부른다.
     */
    private fun shellCommand(code: String, stackName: String, region: String): String {
        val base = "${webAppProperties.url.trimEnd('/')}$PUBLIC_API_PREFIX/aws/install/$code"
        val file = "$stackName.yaml"
        val accountJson = "\"{\\\"accountId\\\":\\\"\$(aws sts get-caller-identity --query Account --output text)\\\"}\""
        return listOf(
            "curl -fsS -o $file '$base/template'",
            "aws cloudformation deploy --region $region --stack-name $stackName --template-file $file " +
                "--capabilities CAPABILITY_NAMED_IAM --no-fail-on-empty-changeset",
            "curl -sS --fail-with-body --retry $RETRIES --retry-delay $RETRY_DELAY_SECONDS " +
                "-H 'Content-Type: application/json' -d $accountJson '$base/complete'",
        ).joinToString(" && ")
    }

    companion object {
        // 웹 앱 주소의 /api 아래를 접두사를 떼고 이 서버로 넘긴다(Caddy)
        private const val PUBLIC_API_PREFIX = "/api"
        private const val RETRIES = 12
        private const val RETRY_DELAY_SECONDS = 5
    }
}

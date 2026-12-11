package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.OciInstallCodeRepository
import com.duro.kukie.cluster.domain.OciInstallTicket
import com.duro.kukie.cluster.presentation.dto.response.OciInstallCodeResponse
import com.duro.kukie.global.config.properties.WebAppProperties
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * 팀 관리자가 Oracle 계정을 연결할 1회용 코드를 만들고, 고객이 OCI Cloud Shell 에 붙여 넣을 한 줄 명령을 돌려준다. 명령은 이 코드의
 * 스크립트를 받아 돌린다 — 서비스 사용자·그룹·정책·기밀 앱·신뢰 설정을 만들고 Kukie 에 알린다([CompleteOciInstallService]).
 * 같은 팀에서 같은 관리자가 다시 만들면 앞 코드는 못 쓴다.
 */
@Service
class IssueOciInstallCodeService(
    private val clusterPermission: ClusterPermission,
    private val ociInstallCodeRepository: OciInstallCodeRepository,
    private val webAppProperties: WebAppProperties,
) {

    private val clock: Clock = Clock.systemUTC()

    operator fun invoke(teamId: UUID, userId: UUID): OciInstallCodeResponse {
        clusterPermission.requireTeamAdmin(teamId, userId)
        val code = InstallCodes.newCode()
        ociInstallCodeRepository.replace(InstallCodes.hash(code), OciInstallTicket(teamId = teamId, issuedBy = userId), InstallCodes.TTL)
        return OciInstallCodeResponse(
            code = code,
            // 스크립트가 범위를 터미널에서 묻기 때문에 파이프가 아니라 프로세스 치환으로 돌린다. 코드가 없으면 서버가 실패 스크립트를 준다
            command = "bash <(curl -sS '${OciInstallScript.installUrl(webAppProperties.url, code)}/script')",
            expiresAt = Instant.now(clock).plus(InstallCodes.TTL),
            cloudShellUrl = IssueOkeInstallCodeService.CLOUD_SHELL_URL,
            resourceName = OciConnections.resourceName(teamId),
        )
    }
}

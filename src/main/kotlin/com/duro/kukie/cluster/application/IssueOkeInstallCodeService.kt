package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.port.`in`.IssueOkeInstallCodeCommand
import com.duro.kukie.cluster.domain.OkeInstallCodeRepository
import com.duro.kukie.cluster.domain.OkeInstallTicket
import com.duro.kukie.cluster.exception.OkeInstallOptionsInvalidException
import com.duro.kukie.cluster.presentation.dto.response.OkeInstallCodeResponse
import com.duro.kukie.global.config.properties.WebAppProperties
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant

/**
 * 팀 관리자가 고른 권한·namespace 를 담은 1회용 OKE 연결 코드를 만들고, 고객이 OCI Cloud Shell 에 붙여 넣을 한 줄 명령을
 * 돌려준다. 명령은 이 코드의 스크립트를 받아 돌린다 — 클러스터를 고르고, Kukie 전용 ServiceAccount 와 권한을 만들고, 그 토큰
 * kubeconfig 로 등록을 마친다([CompleteOkeInstallService]). 같은 팀에서 같은 관리자가 다시 만들면 앞 코드는 못 쓴다.
 */
@Service
class IssueOkeInstallCodeService(
    private val clusterPermission: ClusterPermission,
    private val okeInstallCodeRepository: OkeInstallCodeRepository,
    private val webAppProperties: WebAppProperties,
) {

    private val clock: Clock = Clock.systemUTC()

    operator fun invoke(command: IssueOkeInstallCodeCommand): OkeInstallCodeResponse {
        clusterPermission.requireTeamAdmin(command.teamId, command.userId)
        command.options.problem()?.let { throw OkeInstallOptionsInvalidException(it) }
        val code = InstallCodes.newCode()
        okeInstallCodeRepository.replace(
            InstallCodes.hash(code),
            OkeInstallTicket(teamId = command.teamId, issuedBy = command.userId, options = command.options),
            InstallCodes.TTL,
        )
        return OkeInstallCodeResponse(
            code = code,
            command = shellCommand(code),
            expiresAt = Instant.now(clock).plus(InstallCodes.TTL),
            cloudShellUrl = CLOUD_SHELL_URL,
        )
    }

    /**
     * Cloud Shell(bash, oci, kubectl, curl, jq) 한 줄. 스크립트는 클러스터 번호를 터미널에서 묻기 때문에 파이프(`| bash`)가 아니라
     * 프로세스 치환으로 돌린다. curl 에 -f 를 주지 않는다 — 코드가 없거나 만료되면 서버가 그 까닭을 찍고 실패하는 스크립트를 준다.
     */
    private fun shellCommand(code: String): String =
        "bash <(curl -sS '${OkeInstallScript.installUrl(webAppProperties.url, code)}/script')"

    companion object {
        /** OCI 콘솔을 Cloud Shell 을 연 채로 연다. 리전은 콘솔에 로그인한 사용자의 것이다. */
        const val CLOUD_SHELL_URL = "https://cloud.oracle.com/?cloudshell=true"
    }
}

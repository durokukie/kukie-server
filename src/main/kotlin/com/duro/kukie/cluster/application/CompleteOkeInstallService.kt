package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.OkeInstallCodes.findOrThrow
import com.duro.kukie.cluster.application.port.`in`.RegisterClusterCommand
import com.duro.kukie.cluster.application.port.out.ApiServerProbe
import com.duro.kukie.cluster.application.port.out.KubeconfigParser
import com.duro.kukie.cluster.domain.OkeInstallCodeRepository
import com.duro.kukie.cluster.domain.OkeInstallTicket
import com.duro.kukie.cluster.exception.ClusterNameTakenException
import com.duro.kukie.cluster.exception.OkeInstallOptionsInvalidException
import com.duro.kukie.cluster.exception.OkeInstallTooManyAttemptsException
import com.duro.kukie.cluster.presentation.dto.response.ClusterResponse
import org.springframework.stereotype.Service

/**
 * OCI Cloud Shell 스크립트의 마지막 단계. 스크립트가 만든 ServiceAccount 토큰 kubeconfig 를 받아, 코드를 만든 팀 관리자의
 * 이름으로 kubeconfig 등록([RegisterClusterService])과 똑같이 등록한다(검사·암호화 저장·같은 클러스터 거절). 그 전에 Kukie
 * 서버가 그 주소와 토큰으로 기본 namespace 를 실제로 읽어 본다 — 접근 허용 IP 목록에 막혔으면 등록하지 않고 그 까닭을 준다.
 * 성공하면 코드를 지운다. 실패하면 코드는 남아 같은 명령을 다시 돌릴 수 있다.
 */
@Service
class CompleteOkeInstallService(
    private val okeInstallCodeRepository: OkeInstallCodeRepository,
    private val clusterPermission: ClusterPermission,
    private val kubeconfigParser: KubeconfigParser,
    private val apiServerProbe: ApiServerProbe,
    private val registerClusterService: RegisterClusterService,
) {

    operator fun invoke(code: String, kubeconfig: String, okeClusterName: String?): String {
        val ticket = okeInstallCodeRepository.findOrThrow(code)
        val codeHash = InstallCodes.hash(code)
        // 시도마다 고객 클러스터에 닿아 보므로 한 코드로 끝없이 부르지 못하게 한다
        if (okeInstallCodeRepository.countAttempt(codeHash, InstallCodes.TTL) > InstallCodes.MAX_ATTEMPTS) {
            throw OkeInstallTooManyAttemptsException()
        }
        // 클러스터에 닿아 보기 전에 코드를 만든 사람이 아직 관리자인지 본다(등록도 다시 본다)
        clusterPermission.requireTeamAdmin(ticket.teamId, ticket.issuedBy)
        ticket.options.problem()?.let { throw OkeInstallOptionsInvalidException(it) }

        val namespace = ticket.options.defaultNamespace
        apiServerProbe.check(kubeconfigParser.parse(kubeconfig, null), namespace)
        val cluster = register(ticket, kubeconfig, okeClusterName)
        okeInstallCodeRepository.delete(codeHash, ticket)
        return "Kukie: OKE 클러스터를 '${cluster.name}' 이름으로 등록했습니다(기본 namespace $namespace). Kukie 화면으로 돌아가세요."
    }

    /**
     * 화면에서 이름을 정했으면 그 이름, 아니면 OKE 클러스터 이름으로 등록한다. OKE 이름이 팀에 이미 있으면 뒤에 -2, -3… 을 붙인다
     * (화면에서 정한 이름은 바꾸지 않고 거절한다).
     */
    private fun register(ticket: OkeInstallTicket, kubeconfig: String, okeClusterName: String?): ClusterResponse {
        val chosen = ticket.options.clusterName
        val names = if (chosen != null) {
            listOf(chosen)
        } else {
            val base = okeClusterName?.trim()?.take(NAME_MAX)?.ifEmpty { null } ?: DEFAULT_NAME
            listOf(base) + (2..NAME_TRIES).map { "${base.take(NAME_MAX - 3)}-$it" }
        }
        names.forEachIndexed { index, name ->
            try {
                return registerClusterService(
                    RegisterClusterCommand(
                        userId = ticket.issuedBy,
                        teamId = ticket.teamId,
                        name = name,
                        kubeconfig = kubeconfig,
                        context = null,
                        namespace = ticket.options.defaultNamespace,
                    ),
                )
            } catch (exception: ClusterNameTakenException) {
                if (index == names.lastIndex) throw exception
            }
        }
        error("unreachable")
    }

    private companion object {
        const val NAME_MAX = 100
        const val NAME_TRIES = 9
        const val DEFAULT_NAME = "oke"
    }
}

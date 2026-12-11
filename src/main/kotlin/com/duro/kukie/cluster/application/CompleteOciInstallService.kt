package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.port.`in`.CompleteOciInstallCommand
import com.duro.kukie.cluster.application.port.out.OciAccessGateway
import com.duro.kukie.cluster.application.port.out.OciTarget
import com.duro.kukie.cluster.domain.OciConnection
import com.duro.kukie.cluster.domain.OciConnectionRepository
import com.duro.kukie.cluster.domain.OciInstallCodeRepository
import com.duro.kukie.cluster.exception.OciInstallCodeNotFoundException
import com.duro.kukie.cluster.exception.OciInstallInvalidException
import com.duro.kukie.cluster.exception.OciInstallTooManyAttemptsException
import com.duro.kukie.cluster.presentation.dto.request.CompleteOciInstallRequest
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.LocalDateTime

/**
 * OCI Cloud Shell 스크립트의 마지막 단계. 스크립트가 만든 기밀 앱·신뢰 설정으로 Kukie 가 실제로 토큰을 맞바꾸고 홈 리전의 OKE 목록을
 * 읽어 본 뒤에야(AWS 의 "맡아 보고 저장"과 같다) 코드를 만든 팀 관리자의 이름으로 연결을 저장한다. 같은 팀이 같은 테넌시를 다시
 * 연결하면 그 연결을 새 값으로 바꾼다. 성공하면 코드를 지운다. 실패하면 코드는 남아 같은 명령을 다시 돌릴 수 있다.
 *
 * OCI 를 부르는 동안 DB 연결을 쥐지 않게 트랜잭션을 걸지 않는다(저장은 save 한 번).
 */
@Service
class CompleteOciInstallService(
    private val ociInstallCodeRepository: OciInstallCodeRepository,
    private val ociConnectionRepository: OciConnectionRepository,
    private val clusterPermission: ClusterPermission,
    private val ociAccessGateway: OciAccessGateway,
    private val ociConnections: OciConnections,
) {

    private val clock: Clock = Clock.systemDefaultZone()

    operator fun invoke(command: CompleteOciInstallCommand): String {
        val ticket = InstallCodes.find(command.code) { ociInstallCodeRepository.find(it) } ?: throw OciInstallCodeNotFoundException()
        val codeHash = InstallCodes.hash(command.code)
        // 시도마다 고객 테넌시에서 토큰을 맞바꾸므로 한 코드로 끝없이 부르지 못하게 한다
        if (ociInstallCodeRepository.countAttempt(codeHash, InstallCodes.TTL) > InstallCodes.MAX_ATTEMPTS) {
            throw OciInstallTooManyAttemptsException()
        }
        clusterPermission.requireTeamAdmin(ticket.teamId, ticket.issuedBy)
        val settings = command.settings
        val region = Regex(CompleteOciInstallRequest.REGION)
        if (settings.regions.any { !region.matches(it) }) throw OciInstallInvalidException("regions 에 OCI 리전이 아닌 값이 있습니다.")
        if (settings.homeRegion !in settings.regions) throw OciInstallInvalidException("홈 리전이 구독한 리전 목록에 없습니다.")

        val target = OciTarget(
            teamId = ticket.teamId,
            tenancyId = command.tenancyId,
            homeRegion = settings.homeRegion,
            regions = settings.regions,
            domainUrl = settings.domainUrl,
            compartmentId = settings.compartmentId,
            clientId = settings.clientId,
            clientSecret = command.clientSecret,
        )
        ociAccessGateway.verify(target)

        val now = LocalDateTime.now(clock)
        val secret = ociConnections.encryptSecret(command.clientSecret)
        val existing = ociConnectionRepository.findByTeamIdAndTenancyId(ticket.teamId, command.tenancyId)
        if (existing != null) {
            val previous = ociConnections.targetOf(existing)
            existing.reconnect(ticket.issuedBy, settings, secret, now)
            ociConnectionRepository.save(existing)
            ociAccessGateway.forget(previous)
        } else {
            try {
                ociConnectionRepository.saveAndFlush(OciConnection(ticket.teamId, ticket.issuedBy, command.tenancyId, settings, secret, now))
            } catch (_: DataIntegrityViolationException) {
                // 같은 명령을 두 번 동시에 돌렸다. 먼저 저장한 쪽을 새 값으로 바꾼다
                val saved = ociConnectionRepository.findByTeamIdAndTenancyId(ticket.teamId, command.tenancyId) ?: throw OciInstallCodeNotFoundException()
                saved.reconnect(ticket.issuedBy, settings, secret, now)
                ociConnectionRepository.save(saved)
            }
        }
        ociInstallCodeRepository.delete(codeHash, ticket)
        val scope = if (settings.compartmentId == command.tenancyId) "테넌시 전체" else "컴파트먼트 하나"
        return "Kukie: Oracle 계정(테넌시 …${command.tenancyId.takeLast(TAIL)}, 범위 $scope)을 연결했습니다. Kukie 화면으로 돌아가 OKE 클러스터를 고르세요."
    }

    private companion object {
        const val TAIL = 8
    }
}

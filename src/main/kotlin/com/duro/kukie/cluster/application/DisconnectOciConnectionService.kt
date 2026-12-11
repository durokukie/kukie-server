package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.port.out.OciAccessGateway
import com.duro.kukie.cluster.domain.OciConnectionRepository
import com.duro.kukie.cluster.presentation.dto.response.OciDisconnectionResponse
import com.duro.kukie.global.config.properties.WebAppProperties
import com.duro.kukie.global.util.logger
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * Oracle 계정 연결 해제. Kukie 쪽 연결(client secret 포함)을 지우고, 고객이 OCI Cloud Shell 에서 Kukie 가 만든 것을 지울 한 줄
 * 명령을 돌려준다(Kukie 서비스 사용자에게는 그것들을 지울 권한이 없다).
 *
 * 등록한 OKE 는 남긴다 — 그 사이 연결할 때 오류가 나고, 같은 테넌시를 다시 연결하면 그대로 이어진다.
 */
@Service
class DisconnectOciConnectionService(
    private val ociConnectionRepository: OciConnectionRepository,
    private val clusterPermission: ClusterPermission,
    private val ociConnections: OciConnections,
    private val ociAccessGateway: OciAccessGateway,
    private val webAppProperties: WebAppProperties,
) {

    private val log = logger()

    operator fun invoke(connectionId: UUID, userId: UUID): OciDisconnectionResponse {
        val connection = clusterPermission.requireWritableOciConnection(connectionId, userId)
        ociConnectionRepository.delete(connection)
        try {
            ociAccessGateway.forget(ociConnections.targetOf(connection))
        } catch (exception: RuntimeException) {
            log.warn("OCI 세션을 버리지 못했습니다: connection={} reason={}", connection.id, exception.javaClass.simpleName)
        }
        val name = OciConnections.resourceName(connection.teamId)
        return OciDisconnectionResponse(
            uninstallCommand = OciInstallScript.uninstallCommand(webAppProperties.url, name),
            resourceName = name,
            cloudShellUrl = IssueOkeInstallCodeService.CLOUD_SHELL_URL,
        )
    }
}

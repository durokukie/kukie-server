package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.OciConnectionRepository
import com.duro.kukie.cluster.presentation.dto.response.OciConnectionResponse
import org.springframework.stereotype.Service
import java.util.UUID

/** 팀이 연결한 Oracle 테넌시 목록. 해제한 연결은 지워져 보이지 않는다. 화면이 연결을 기다리는 동안 몇 초마다 묻는다. */
@Service
class GetOciConnectionsService(
    private val ociConnectionRepository: OciConnectionRepository,
    private val clusterPermission: ClusterPermission,
) {

    operator fun invoke(teamId: UUID, userId: UUID): List<OciConnectionResponse> {
        clusterPermission.requireTeamAdmin(teamId, userId)
        return ociConnectionRepository.findAllByTeamIdOrderByCreatedAt(teamId).map(OciConnectionResponse::from)
    }
}

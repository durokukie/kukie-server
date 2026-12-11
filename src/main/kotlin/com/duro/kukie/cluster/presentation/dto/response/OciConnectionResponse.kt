package com.duro.kukie.cluster.presentation.dto.response

import com.duro.kukie.cluster.application.OciConnections
import com.duro.kukie.cluster.domain.OciConnection
import java.time.LocalDateTime
import java.util.UUID

/** 연결된 Oracle 테넌시 하나. client secret 은 내지 않는다. */
data class OciConnectionResponse(
    val id: UUID,
    val tenancyId: String,
    val homeRegion: String,
    /** OKE 후보를 찾는 리전(테넌시가 구독한 리전). */
    val regions: List<String>,
    /** Kukie 에 준 범위. 테넌시 전체면 테넌시 OCID 다. */
    val compartmentId: String,
    val wholeTenancy: Boolean,
    val domainUrl: String,
    /** 고객 테넌시에 만든 사용자·그룹·정책·앱·신뢰 설정의 이름. */
    val resourceName: String,
    val connectedAt: LocalDateTime,
) {
    companion object {
        fun from(connection: OciConnection) = OciConnectionResponse(
            id = connection.id,
            tenancyId = connection.tenancyId,
            homeRegion = connection.homeRegion,
            regions = connection.regionList,
            compartmentId = connection.compartmentId,
            wholeTenancy = connection.wholeTenancy,
            domainUrl = connection.domainUrl,
            resourceName = OciConnections.resourceName(connection.teamId),
            connectedAt = connection.connectedAt,
        )
    }
}

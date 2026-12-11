package com.duro.kukie.cluster.domain

import com.duro.kukie.global.entity.BaseTimeEntity
import com.github.f4b6a3.uuid.UuidCreator
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * 팀이 고객 OCI 테넌시에 들어가는 연결. 고객의 Cloud Shell 스크립트가 만든 서비스 사용자·기밀 앱·Identity Propagation Trust 를
 * 가리키고, Kukie 는 팀 OIDC 토큰을 그 앱의 client id·secret 으로 맞바꿔 짧은 OCI 세션(UPST)을 얻는다. 팀·테넌시마다 하나다.
 * 연결을 해제하면 행을 지운다 — 등록한 OKE 는 테넌시로 연결을 찾으므로 같은 테넌시를 다시 연결하면 그대로 이어진다.
 */
@Entity
@Table(name = "tbl_oci_connection")
class OciConnection(
    teamId: UUID,
    createdBy: UUID,
    tenancyId: String,
    settings: OciConnectionSettings,
    clientSecret: String,
    connectedAt: LocalDateTime,
) : BaseTimeEntity() {

    @Id
    var id: UUID = UuidCreator.getTimeOrderedEpoch()
        protected set

    @Column(name = "team_id", nullable = false)
    var teamId = teamId
        protected set

    @Column(name = "created_by", nullable = false)
    var createdBy = createdBy
        protected set

    @Column(name = "tenancy_id", nullable = false)
    var tenancyId = tenancyId
        protected set

    @Column(name = "home_region", nullable = false, length = 50)
    var homeRegion = settings.homeRegion
        protected set

    /** 테넌시가 구독한 리전(쉼표로 잇는다). OKE 후보를 이 리전들에서 찾는다. */
    @Column(name = "regions", nullable = false, length = 1000)
    var regions = settings.regions.joinToString(",")
        protected set

    @Column(name = "domain_url", nullable = false)
    var domainUrl = settings.domainUrl
        protected set

    /** Kukie 에 준 범위. 테넌시 전체면 테넌시 OCID, 컴파트먼트 하나면 그 OCID 다. */
    @Column(name = "compartment_id", nullable = false)
    var compartmentId = settings.compartmentId
        protected set

    @Column(name = "service_user_id", nullable = false)
    var serviceUserId = settings.serviceUserId
        protected set

    @Column(name = "client_id", nullable = false)
    var clientId = settings.clientId
        protected set

    /** CredentialCipher 로 암호화한 기밀 앱 client secret. 응답·로그에 내지 않는다. */
    @Column(name = "client_secret", nullable = false, columnDefinition = "text")
    var clientSecret = clientSecret
        protected set

    @Column(name = "trust_id", nullable = false)
    var trustId = settings.trustId
        protected set

    @Column(name = "connected_at", nullable = false)
    var connectedAt = connectedAt
        protected set

    val regionList: List<String>
        get() = regions.split(',').filter { it.isNotEmpty() }

    val wholeTenancy: Boolean
        get() = compartmentId == tenancyId

    /** 같은 테넌시에 연결 명령을 다시 돌렸다. 스크립트가 새로 만든(또는 다시 읽은) 값으로 바꾼다. */
    fun reconnect(createdBy: UUID, settings: OciConnectionSettings, clientSecret: String, connectedAt: LocalDateTime) {
        this.createdBy = createdBy
        this.homeRegion = settings.homeRegion
        this.regions = settings.regions.joinToString(",")
        this.domainUrl = settings.domainUrl
        this.compartmentId = settings.compartmentId
        this.serviceUserId = settings.serviceUserId
        this.clientId = settings.clientId
        this.clientSecret = clientSecret
        this.trustId = settings.trustId
        this.connectedAt = connectedAt
    }
}

/** 스크립트가 알려 준 테넌시 설정(비밀 값 제외). */
data class OciConnectionSettings(
    val homeRegion: String,
    val regions: List<String>,
    val domainUrl: String,
    val compartmentId: String,
    val serviceUserId: String,
    val clientId: String,
    val trustId: String,
)

package com.duro.kukie.cluster.presentation.dto.request

import com.duro.kukie.cluster.application.port.`in`.CompleteOciInstallCommand
import com.duro.kukie.cluster.domain.OciConnectionSettings
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

/** OCI Cloud Shell 스크립트가 만든(또는 다시 읽은) 테넌시 설정. clientSecret 은 응답·로그에 내지 않는다. */
class CompleteOciInstallRequest(
    @field:NotNull(message = "tenancyId 가 필요합니다.")
    @field:Pattern(regexp = TENANCY, message = "tenancyId 가 테넌시 OCID 가 아닙니다.")
    val tenancyId: String?,

    @field:NotNull(message = "homeRegion 이 필요합니다.")
    @field:Pattern(regexp = REGION, message = "homeRegion 이 OCI 리전이 아닙니다.")
    val homeRegion: String?,

    @field:NotEmpty(message = "regions 가 필요합니다.")
    @field:Size(max = 60, message = "regions 가 너무 많습니다.")
    val regions: List<String>?,

    @field:NotNull(message = "domainUrl 이 필요합니다.")
    @field:Pattern(regexp = DOMAIN_URL, message = "domainUrl 이 OCI identity domain 주소가 아닙니다.")
    val domainUrl: String?,

    @field:NotNull(message = "compartmentId 가 필요합니다.")
    @field:Pattern(regexp = COMPARTMENT, message = "compartmentId 가 테넌시나 컴파트먼트 OCID 가 아닙니다.")
    val compartmentId: String?,

    @field:NotNull(message = "serviceUserId 가 필요합니다.")
    @field:Pattern(regexp = USER, message = "serviceUserId 가 사용자 OCID 가 아닙니다.")
    val serviceUserId: String?,

    @field:NotNull(message = "clientId 가 필요합니다.")
    @field:Pattern(regexp = SCIM_ID, message = "clientId 형식이 올바르지 않습니다.")
    val clientId: String?,

    @field:NotNull(message = "clientSecret 이 필요합니다.")
    @field:Pattern(regexp = SECRET, message = "clientSecret 형식이 올바르지 않습니다.")
    val clientSecret: String?,

    @field:NotNull(message = "trustId 가 필요합니다.")
    @field:Pattern(regexp = SCIM_ID, message = "trustId 형식이 올바르지 않습니다.")
    val trustId: String?,
) {
    fun toCommand(code: String) = CompleteOciInstallCommand(
        code = code,
        tenancyId = checkNotNull(tenancyId),
        settings = OciConnectionSettings(
            homeRegion = checkNotNull(homeRegion),
            regions = checkNotNull(regions).distinct(),
            domainUrl = checkNotNull(domainUrl).removeSuffix("/").removeSuffix(":443"),
            compartmentId = checkNotNull(compartmentId),
            serviceUserId = checkNotNull(serviceUserId),
            clientId = checkNotNull(clientId),
            trustId = checkNotNull(trustId),
        ),
        clientSecret = checkNotNull(clientSecret),
    )

    override fun toString(): String = "CompleteOciInstallRequest(tenancyId=$tenancyId)"

    companion object {
        const val TENANCY = "^ocid1\\.tenancy\\.oc1\\.\\.[a-z0-9]{20,100}$"
        const val COMPARTMENT = "^ocid1\\.(tenancy|compartment)\\.oc1\\.\\.[a-z0-9]{20,100}$"
        const val USER = "^ocid1\\.user\\.oc1\\.\\.[a-z0-9]{20,100}$"
        const val REGION = "^[a-z]{2,}(-[a-z]+)+-[0-9]{1,2}$"
        // 고객 테넌시가 준 주소를 서버가 부르므로 OCI identity domain 주소 꼴만 받는다
        const val DOMAIN_URL = "^https://idcs-[0-9a-f]{16,64}\\.identity\\.oraclecloud\\.com(:443)?/?$"
        const val SCIM_ID = "^[A-Za-z0-9_-]{8,128}$"
        const val SECRET = "^[A-Za-z0-9._~+/=-]{8,512}$"
    }
}

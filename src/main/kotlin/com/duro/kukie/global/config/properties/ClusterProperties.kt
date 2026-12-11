package com.duro.kukie.global.config.properties

import jakarta.validation.constraints.NotBlank
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated

@Validated
@ConfigurationProperties(prefix = "cluster")
data class ClusterProperties(
    @field:NotBlank val credentialKey: String,
    val allowLocal: Boolean = false,
    /**
     * Kukie 서버가 고객 클러스터 API 로 나갈 때의 공인 주소(CIDR). 고객이 EKS publicAccessCidrs·OKE 보안 규칙으로 API 를
     * 막았다면 이 주소를 허용 목록에 넣어야 한다. 환경마다 다르다(NAT 주소). 비어 있으면 화면·오류에 주소를 싣지 않는다.
     */
    val egressCidrs: List<String> = emptyList(),
) {
    init {
        require(egressCidrs.all { CIDR.matches(it) }) { "cluster.egress-cidrs 는 쉼표로 나눈 CIDR(예: 203.0.113.10/32)이어야 합니다" }
    }

    private companion object {
        private val CIDR = Regex("""[0-9A-Fa-f:.]+/\d{1,3}""")
    }
}

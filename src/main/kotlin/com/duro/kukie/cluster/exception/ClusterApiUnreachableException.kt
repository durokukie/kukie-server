package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class ClusterApiUnreachableException(
    // Swagger 의 ApiErrorResponses 가 인자 없이 만들어 오류 코드를 읽는다
    apiServer: String? = null,
    /** Kukie 가 나가는 주소(cluster.egress-cidrs). 있으면 그 주소를 허용 목록에 넣으라고 적는다. */
    egressCidrs: List<String> = emptyList(),
) : BusinessException(ClusterErrorCode.CLUSTER_API_UNREACHABLE, messageOf(apiServer, egressCidrs)) {

    private companion object {
        fun messageOf(apiServer: String?, egressCidrs: List<String>): String {
            val egress = if (egressCidrs.isEmpty()) {
                "나가는 IP 는 Kukie 에 문의해 주세요."
            } else {
                "Kukie 주소 ${egressCidrs.joinToString(", ")} 를 API 허용 목록에 넣어 주세요."
            }
            val server = apiServer?.let { " (주소: $it)" }.orEmpty()
            return "${ClusterErrorCode.CLUSTER_API_UNREACHABLE.message} $egress$server"
        }
    }
}

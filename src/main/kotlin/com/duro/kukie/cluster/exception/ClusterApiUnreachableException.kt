package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class ClusterApiUnreachableException(
    // Swagger 의 ApiErrorResponses 가 인자 없이 만들어 오류 코드를 읽는다
    apiServer: String? = null,
) : BusinessException(
    ClusterErrorCode.CLUSTER_API_UNREACHABLE,
    apiServer?.let { "${ClusterErrorCode.CLUSTER_API_UNREACHABLE.message} (주소: $it)" } ?: ClusterErrorCode.CLUSTER_API_UNREACHABLE.message,
)

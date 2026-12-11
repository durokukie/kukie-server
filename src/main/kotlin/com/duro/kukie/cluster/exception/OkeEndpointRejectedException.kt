package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OkeEndpointRejectedException(
    // Swagger 의 ApiErrorResponses 가 인자 없이 만들어 오류 코드를 읽는다
    reason: String = ClusterErrorCode.OKE_ENDPOINT_REJECTED.message,
) : BusinessException(ClusterErrorCode.OKE_ENDPOINT_REJECTED, reason)

package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OciTokenExchangeFailedException(
    // Swagger 의 ApiErrorResponses 가 인자 없이 만들어 오류 코드를 읽는다
    reason: String = ClusterErrorCode.OCI_TOKEN_EXCHANGE_FAILED.message,
) : BusinessException(ClusterErrorCode.OCI_TOKEN_EXCHANGE_FAILED, reason)

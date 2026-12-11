package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OkeInstallOptionsInvalidException(
    // Swagger 의 ApiErrorResponses 가 인자 없이 만들어 오류 코드를 읽는다
    reason: String = ClusterErrorCode.OKE_INSTALL_OPTIONS_INVALID.message,
) : BusinessException(ClusterErrorCode.OKE_INSTALL_OPTIONS_INVALID, reason)

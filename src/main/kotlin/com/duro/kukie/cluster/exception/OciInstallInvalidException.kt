package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OciInstallInvalidException(
    // Swagger 의 ApiErrorResponses 가 인자 없이 만들어 오류 코드를 읽는다
    reason: String = ClusterErrorCode.OCI_INSTALL_INVALID.message,
) : BusinessException(ClusterErrorCode.OCI_INSTALL_INVALID, reason)

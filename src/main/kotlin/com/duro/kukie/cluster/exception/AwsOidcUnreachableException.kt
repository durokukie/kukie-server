package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class AwsOidcUnreachableException : BusinessException(ClusterErrorCode.AWS_OIDC_UNREACHABLE)

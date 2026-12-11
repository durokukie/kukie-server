package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OciUnreachableException : BusinessException(ClusterErrorCode.OCI_UNREACHABLE)

package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OciAccessDeniedException : BusinessException(ClusterErrorCode.OCI_ACCESS_DENIED)

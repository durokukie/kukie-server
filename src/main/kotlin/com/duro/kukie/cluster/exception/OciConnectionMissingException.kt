package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OciConnectionMissingException : BusinessException(ClusterErrorCode.OCI_CONNECTION_MISSING)

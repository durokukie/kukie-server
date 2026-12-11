package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OciConnectionNotFoundException : BusinessException(ClusterErrorCode.OCI_CONNECTION_NOT_FOUND)

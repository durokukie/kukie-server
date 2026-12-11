package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OkeClusterNotReadyException : BusinessException(ClusterErrorCode.OKE_CLUSTER_NOT_READY)

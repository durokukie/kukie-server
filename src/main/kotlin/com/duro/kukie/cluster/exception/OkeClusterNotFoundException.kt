package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OkeClusterNotFoundException : BusinessException(ClusterErrorCode.OKE_CLUSTER_NOT_FOUND)

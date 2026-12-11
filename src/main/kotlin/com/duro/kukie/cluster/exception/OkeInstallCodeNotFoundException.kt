package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OkeInstallCodeNotFoundException : BusinessException(ClusterErrorCode.OKE_INSTALL_CODE_NOT_FOUND)

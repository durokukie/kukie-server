package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OciInstallCodeNotFoundException : BusinessException(ClusterErrorCode.OCI_INSTALL_CODE_NOT_FOUND)

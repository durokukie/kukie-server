package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class OciInstallTooManyAttemptsException : BusinessException(ClusterErrorCode.OCI_INSTALL_TOO_MANY_ATTEMPTS)

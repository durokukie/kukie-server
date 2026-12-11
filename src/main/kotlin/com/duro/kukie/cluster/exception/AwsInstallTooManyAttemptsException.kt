package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class AwsInstallTooManyAttemptsException : BusinessException(ClusterErrorCode.AWS_INSTALL_TOO_MANY_ATTEMPTS)

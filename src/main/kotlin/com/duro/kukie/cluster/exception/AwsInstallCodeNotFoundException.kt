package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class AwsInstallCodeNotFoundException : BusinessException(ClusterErrorCode.AWS_INSTALL_CODE_NOT_FOUND)

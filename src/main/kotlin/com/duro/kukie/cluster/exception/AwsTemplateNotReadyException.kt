package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class AwsTemplateNotReadyException : BusinessException(ClusterErrorCode.AWS_TEMPLATE_NOT_READY)

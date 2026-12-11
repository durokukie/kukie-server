package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class AwsAccountAlreadyConnectedException : BusinessException(ClusterErrorCode.AWS_ACCOUNT_ALREADY_CONNECTED)

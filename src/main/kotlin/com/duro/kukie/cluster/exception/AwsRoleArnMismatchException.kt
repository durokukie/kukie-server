package com.duro.kukie.cluster.exception

import com.duro.kukie.global.exception.BusinessException

class AwsRoleArnMismatchException : BusinessException(ClusterErrorCode.AWS_ROLE_ARN_MISMATCH)

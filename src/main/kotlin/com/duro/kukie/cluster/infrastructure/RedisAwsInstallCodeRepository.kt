package com.duro.kukie.cluster.infrastructure

import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.AwsInstallCodeRepository
import com.duro.kukie.cluster.domain.AwsInstallTicket
import com.duro.kukie.cluster.domain.AwsStackOptions
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Repository
import java.time.Duration
import java.util.UUID

/**
 * 코드 해시마다 Redis 해시 하나(aws-install-code:<해시>)와, 연결마다 지금 코드의 해시(aws-install-code:connection:<연결>)를 둔다.
 * 둘 다 코드와 같이 만료된다.
 */
@Repository
class RedisAwsInstallCodeRepository(
    redisTemplate: StringRedisTemplate,
) : AwsInstallCodeRepository {

    private val store = RedisInstallCodeStore(redisTemplate, KEY_PREFIX)

    override fun replace(codeHash: String, ticket: AwsInstallTicket, ttl: Duration) {
        val options = ticket.options
        store.replace(
            codeHash,
            owner(ticket.connectionId),
            buildMap {
                put(CONNECTION_ID, ticket.connectionId.toString())
                put(ISSUED_BY, ticket.issuedBy.toString())
                put(ACCESS_LEVEL, options.accessLevel.value)
                put(ALLOWED_NAMESPACES, options.allowedNamespaces)
                put(GPU_NODE_CONTROL, options.gpuNodeControl.toString())
                options.gpuClusterPattern?.let { put(GPU_CLUSTER_PATTERN, it) }
            },
            ttl,
        )
    }

    override fun find(codeHash: String): AwsInstallTicket? {
        val fields = store.find(codeHash) ?: return null
        return try {
            AwsInstallTicket(
                connectionId = UUID.fromString(fields.getValue(CONNECTION_ID)),
                issuedBy = UUID.fromString(fields.getValue(ISSUED_BY)),
                options = AwsStackOptions(
                    accessLevel = AccessLevel.from(fields.getValue(ACCESS_LEVEL)),
                    allowedNamespaces = fields.getValue(ALLOWED_NAMESPACES),
                    gpuNodeControl = fields.getValue(GPU_NODE_CONTROL).toBooleanStrict(),
                    gpuClusterPattern = fields[GPU_CLUSTER_PATTERN],
                ),
            )
        } catch (_: RuntimeException) {
            // 만료되며 일부 칸만 남았거나 형식이 바뀐 옛 값이다
            null
        }
    }

    override fun delete(codeHash: String, connectionId: UUID) = store.delete(codeHash, owner(connectionId))

    override fun countAttempt(codeHash: String, ttl: Duration): Long = store.countAttempt(codeHash, ttl)

    private fun owner(connectionId: UUID) = "connection:$connectionId"

    companion object {
        private const val KEY_PREFIX = "aws-install-code:"
        private const val CONNECTION_ID = "connectionId"
        private const val ISSUED_BY = "issuedBy"
        private const val ACCESS_LEVEL = "accessLevel"
        private const val ALLOWED_NAMESPACES = "allowedNamespaces"
        private const val GPU_NODE_CONTROL = "gpuNodeControl"
        private const val GPU_CLUSTER_PATTERN = "gpuClusterPattern"
    }
}

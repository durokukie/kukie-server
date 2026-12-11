package com.duro.kukie.cluster.infrastructure

import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.AwsInstallCodeRepository
import com.duro.kukie.cluster.domain.AwsInstallTicket
import com.duro.kukie.cluster.domain.AwsStackOptions
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Repository
import java.time.Duration
import java.util.UUID

/**
 * 코드 해시마다 Redis 해시 하나(aws-install-code:<해시>)와, 연결마다 지금 코드의 해시(aws-install-code:connection:<연결>)를 둔다.
 * 둘 다 코드와 같이 만료된다.
 */
@Repository
class RedisAwsInstallCodeRepository(
    private val redisTemplate: StringRedisTemplate,
) : AwsInstallCodeRepository {

    override fun replace(codeHash: String, ticket: AwsInstallTicket, ttl: Duration) {
        val options = ticket.options
        redisTemplate.opsForHash<String, String>().putAll(
            codeKey(codeHash),
            buildMap {
                put(CONNECTION_ID, ticket.connectionId.toString())
                put(ISSUED_BY, ticket.issuedBy.toString())
                put(ACCESS_LEVEL, options.accessLevel.value)
                put(ALLOWED_NAMESPACES, options.allowedNamespaces)
                put(GPU_NODE_CONTROL, options.gpuNodeControl.toString())
                options.gpuClusterPattern?.let { put(GPU_CLUSTER_PATTERN, it) }
            },
        )
        redisTemplate.expire(codeKey(codeHash), ttl)
        // 앞서 발급한 코드는 더 쓰지 못하게 지운다
        val previous = redisTemplate.opsForValue().getAndSet(connectionKey(ticket.connectionId), codeHash)
        redisTemplate.expire(connectionKey(ticket.connectionId), ttl)
        if (previous != null && previous != codeHash) redisTemplate.delete(listOf(codeKey(previous), attemptKey(previous)))
    }

    override fun find(codeHash: String): AwsInstallTicket? {
        val fields = redisTemplate.opsForHash<String, String>().entries(codeKey(codeHash))
        if (fields.isEmpty()) return null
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

    override fun delete(codeHash: String, connectionId: UUID) {
        redisTemplate.delete(listOf(codeKey(codeHash), attemptKey(codeHash)))
        // 그사이 새 코드를 발급했으면 그 코드의 연결 표시는 남긴다
        redisTemplate.execute(DELETE_IF_SAME, listOf(connectionKey(connectionId)), codeHash)
    }

    override fun countAttempt(codeHash: String, ttl: Duration): Long =
        redisTemplate.execute(COUNT, listOf(attemptKey(codeHash)), ttl.seconds.toString()) ?: Long.MAX_VALUE

    private fun codeKey(codeHash: String) = "$KEY_PREFIX$codeHash"

    private fun attemptKey(codeHash: String) = "${KEY_PREFIX}attempts:$codeHash"

    private fun connectionKey(connectionId: UUID) = "${KEY_PREFIX}connection:$connectionId"

    companion object {
        private const val KEY_PREFIX = "aws-install-code:"
        private const val CONNECTION_ID = "connectionId"
        private const val ISSUED_BY = "issuedBy"
        private const val ACCESS_LEVEL = "accessLevel"
        private const val ALLOWED_NAMESPACES = "allowedNamespaces"
        private const val GPU_NODE_CONTROL = "gpuNodeControl"
        private const val GPU_CLUSTER_PATTERN = "gpuClusterPattern"

        // 첫 시도가 창을 연다. 셈과 만료를 한 번에 해서, 만료가 빠진 키가 영구히 남지 않는다
        private val COUNT = RedisScript.of<Long>(
            """
            local count = redis.call('INCR', KEYS[1])
            if count == 1 or redis.call('TTL', KEYS[1]) < 0 then redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1])) end
            return count
            """.trimIndent(),
            Long::class.java,
        )

        private val DELETE_IF_SAME = RedisScript.of<Long>(
            """
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """.trimIndent(),
            Long::class.java,
        )
    }
}

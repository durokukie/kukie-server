package com.duro.kukie.cluster.infrastructure

import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.OkeInstallCodeRepository
import com.duro.kukie.cluster.domain.OkeInstallOptions
import com.duro.kukie.cluster.domain.OkeInstallTicket
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Repository
import java.time.Duration
import java.util.UUID

/**
 * 코드 해시마다 Redis 해시 하나(oke-install-code:<해시>)와, 팀·관리자마다 지금 코드의 해시
 * (oke-install-code:issuer:<팀>:<관리자>)를 둔다. 둘 다 코드와 같이 만료된다.
 */
@Repository
class RedisOkeInstallCodeRepository(
    redisTemplate: StringRedisTemplate,
) : OkeInstallCodeRepository {

    private val store = RedisInstallCodeStore(redisTemplate, KEY_PREFIX)

    override fun replace(codeHash: String, ticket: OkeInstallTicket, ttl: Duration) {
        val options = ticket.options
        store.replace(
            codeHash,
            owner(ticket),
            buildMap {
                put(TEAM_ID, ticket.teamId.toString())
                put(ISSUED_BY, ticket.issuedBy.toString())
                put(ACCESS_LEVEL, options.accessLevel.value)
                // namespace 이름에는 쉼표가 없다(DNS label)
                put(NAMESPACES, options.namespaces.joinToString(","))
                put(DEFAULT_NAMESPACE, options.defaultNamespace)
                options.clusterName?.let { put(CLUSTER_NAME, it) }
            },
            ttl,
        )
    }

    override fun find(codeHash: String): OkeInstallTicket? {
        val fields = store.find(codeHash) ?: return null
        return try {
            OkeInstallTicket(
                teamId = UUID.fromString(fields.getValue(TEAM_ID)),
                issuedBy = UUID.fromString(fields.getValue(ISSUED_BY)),
                options = OkeInstallOptions(
                    accessLevel = AccessLevel.from(fields.getValue(ACCESS_LEVEL)),
                    namespaces = fields.getValue(NAMESPACES).split(',').filter { it.isNotEmpty() },
                    defaultNamespace = fields.getValue(DEFAULT_NAMESPACE),
                    clusterName = fields[CLUSTER_NAME],
                ),
            )
        } catch (_: RuntimeException) {
            // 만료되며 일부 칸만 남았거나 형식이 바뀐 옛 값이다
            null
        }
    }

    override fun delete(codeHash: String, ticket: OkeInstallTicket) = store.delete(codeHash, owner(ticket))

    override fun countAttempt(codeHash: String, ttl: Duration): Long = store.countAttempt(codeHash, ttl)

    private fun owner(ticket: OkeInstallTicket) = "issuer:${ticket.teamId}:${ticket.issuedBy}"

    companion object {
        private const val KEY_PREFIX = "oke-install-code:"
        private const val TEAM_ID = "teamId"
        private const val ISSUED_BY = "issuedBy"
        private const val ACCESS_LEVEL = "accessLevel"
        private const val NAMESPACES = "namespaces"
        private const val DEFAULT_NAMESPACE = "defaultNamespace"
        private const val CLUSTER_NAME = "clusterName"
    }
}

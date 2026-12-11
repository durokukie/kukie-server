package com.duro.kukie.cluster.infrastructure

import com.duro.kukie.cluster.domain.OciInstallCodeRepository
import com.duro.kukie.cluster.domain.OciInstallTicket
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Repository
import java.time.Duration
import java.util.UUID

/**
 * 코드 해시마다 Redis 해시 하나(oci-install-code:<해시>)와, 팀·관리자마다 지금 코드의 해시
 * (oci-install-code:issuer:<팀>:<관리자>)를 둔다. 둘 다 코드와 같이 만료된다.
 */
@Repository
class RedisOciInstallCodeRepository(
    redisTemplate: StringRedisTemplate,
) : OciInstallCodeRepository {

    private val store = RedisInstallCodeStore(redisTemplate, KEY_PREFIX)

    override fun replace(codeHash: String, ticket: OciInstallTicket, ttl: Duration) {
        store.replace(
            codeHash,
            owner(ticket),
            mapOf(TEAM_ID to ticket.teamId.toString(), ISSUED_BY to ticket.issuedBy.toString()),
            ttl,
        )
    }

    override fun find(codeHash: String): OciInstallTicket? {
        val fields = store.find(codeHash) ?: return null
        return try {
            OciInstallTicket(
                teamId = UUID.fromString(fields.getValue(TEAM_ID)),
                issuedBy = UUID.fromString(fields.getValue(ISSUED_BY)),
            )
        } catch (_: RuntimeException) {
            // 만료되며 일부 칸만 남았거나 형식이 바뀐 옛 값이다
            null
        }
    }

    override fun delete(codeHash: String, ticket: OciInstallTicket) = store.delete(codeHash, owner(ticket))

    override fun countAttempt(codeHash: String, ttl: Duration): Long = store.countAttempt(codeHash, ttl)

    private fun owner(ticket: OciInstallTicket) = "issuer:${ticket.teamId}:${ticket.issuedBy}"

    companion object {
        private const val KEY_PREFIX = "oci-install-code:"
        private const val TEAM_ID = "teamId"
        private const val ISSUED_BY = "issuedBy"
    }
}

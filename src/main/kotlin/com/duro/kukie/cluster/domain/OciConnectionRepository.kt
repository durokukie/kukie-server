package com.duro.kukie.cluster.domain

import com.duro.kukie.cluster.exception.OciConnectionNotFoundException
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.repository.findByIdOrNull
import java.util.UUID

interface OciConnectionRepository : JpaRepository<OciConnection, UUID> {

    fun findAllByTeamIdOrderByCreatedAt(teamId: UUID): List<OciConnection>

    fun findByTeamIdAndTenancyId(teamId: UUID, tenancyId: String): OciConnection?

    fun deleteAllByTeamId(teamId: UUID)
}

fun OciConnectionRepository.findByIdOrThrow(id: UUID): OciConnection =
    findByIdOrNull(id) ?: throw OciConnectionNotFoundException()

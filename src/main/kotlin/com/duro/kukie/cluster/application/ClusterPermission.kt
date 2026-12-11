package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.AwsConnection
import com.duro.kukie.cluster.domain.AwsConnectionRepository
import com.duro.kukie.cluster.domain.Cluster
import com.duro.kukie.cluster.domain.ClusterRepository
import com.duro.kukie.cluster.domain.OciConnection
import com.duro.kukie.cluster.domain.OciConnectionRepository
import com.duro.kukie.cluster.domain.findByIdOrThrow
import com.duro.kukie.cluster.exception.OciConnectionNotFoundException
import org.springframework.data.repository.findByIdOrNull
import com.duro.kukie.cluster.exception.ClusterNotFoundException
import com.duro.kukie.team.domain.TeamMembershipRepository
import com.duro.kukie.team.domain.TeamRole
import com.duro.kukie.team.domain.findByTeamIdAndUserIdOrThrow
import com.duro.kukie.team.exception.NotTeamAdminException
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class ClusterPermission(
    private val clusterRepository: ClusterRepository,
    private val teamMembershipRepository: TeamMembershipRepository,
    private val awsConnectionRepository: AwsConnectionRepository,
    private val ociConnectionRepository: OciConnectionRepository,
) {

    fun requireReadable(clusterId: UUID, userId: UUID): Cluster {
        val cluster = clusterRepository.findByIdOrThrow(clusterId)
        if (!teamMembershipRepository.existsByTeamIdAndUserId(cluster.teamId, userId)) throw ClusterNotFoundException()

        return cluster
    }

    fun requireWritable(clusterId: UUID, userId: UUID): Cluster {
        val cluster = requireReadable(clusterId, userId)
        requireTeamAdmin(cluster.teamId, userId)

        return cluster
    }

    fun requireWritableAwsConnection(connectionId: UUID, userId: UUID): AwsConnection {
        val connection = awsConnectionRepository.findByIdOrThrow(connectionId)
        requireTeamAdmin(connection.teamId, userId)

        return connection
    }

    /** 다른 팀의 연결도 없는 것과 같게 404 다. */
    fun requireWritableOciConnection(connectionId: UUID, userId: UUID): OciConnection {
        val connection = ociConnectionRepository.findByIdOrNull(connectionId) ?: throw OciConnectionNotFoundException()
        if (!teamMembershipRepository.existsByTeamIdAndUserId(connection.teamId, userId)) throw OciConnectionNotFoundException()
        requireTeamAdmin(connection.teamId, userId)

        return connection
    }

    fun requireTeamAdmin(teamId: UUID, userId: UUID) {
        val membership = teamMembershipRepository.findByTeamIdAndUserIdOrThrow(teamId, userId)
        if (membership.role != TeamRole.ADMIN) throw NotTeamAdminException()
    }
}

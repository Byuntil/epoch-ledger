package io.github.byuntil.epoch.spike

import jakarta.persistence.EntityManager
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class SharedTransactionSpikeService(
    private val entityManager: EntityManager,
    private val jdbcClient: JdbcClient,
    private val probe: TransactionProbe,
) {

    @Transactional(rollbackFor = [Exception::class])
    fun place(command: SpikeCommand): TransactionTrace {
        val stakeId = command.stakeId
        val amount = command.amountWei

        entityManager.persist(SpikeStake(stakeId, amount))
        entityManager.flush()
        failIfRequested(command, FailurePoint.AFTER_JPA_FLUSH)

        jdbcClient.sql("insert into spike_journal (stake_id, amount_wei) values(?,?)")
            .params(stakeId, amount.toBigDecimal())
            .update()
        failIfRequested(command, FailurePoint.AFTER_JDBC_JOURNAL)

        jdbcClient.sql("insert into spike_job (stake_id) values(?)")
            .param(stakeId)
            .update()
        failIfRequested(command, FailurePoint.BEFORE_COMPLETION)

        return probe.trace()
    }

    private fun failIfRequested(command: SpikeCommand, point: FailurePoint) {
        val failure = command.failure ?: return
        if (failure.point != point) return

        val seen = probe.rowCounts(command.stakeId)
        when (failure.kind) {
            FailureKind.RUNTIME -> throw InjectedRuntimeFailure(seen)
            FailureKind.CHECKED -> throw InjectedCheckedFailure(seen)
        }


    }
}

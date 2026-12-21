package io.github.byuntil.epoch.spike

import jakarta.persistence.EntityManager
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * S02에서 직접 작성할 클래스. 생성자 의존성과 트랜잭션 선언도 직접 정한다.
 *
 * 한 트랜잭션에서 다음 순서를 지킨다.
 * 1. JPA로 [SpikeStake]를 저장한다.                     → 실패 지점 AFTER_JPA_FLUSH
 * 2. JDBC로 spike_journal에 같은 금액을 넣는다.         → 실패 지점 AFTER_JDBC_JOURNAL
 * 3. JDBC로 spike_job을 넣는다.                         → 실패 지점 BEFORE_COMPLETION
 * 4. [TransactionProbe.trace] 결과를 반환한다.
 *
 * 실패 지점에서는 [TransactionProbe.rowCounts]를 담아 [FailureKind]에 맞는 예외를 던진다.
 * SAVEPOINT는 쓰지 않는다.
 */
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

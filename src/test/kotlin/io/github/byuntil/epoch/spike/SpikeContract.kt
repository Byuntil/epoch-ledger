package io.github.byuntil.epoch.spike

import jakarta.persistence.EntityManager
import org.hibernate.Session
import org.hibernate.jdbc.ReturningWork
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.math.BigInteger
import java.sql.Connection

enum class FailurePoint { AFTER_JPA_FLUSH, AFTER_JDBC_JOURNAL, BEFORE_COMPLETION }

enum class FailureKind { RUNTIME, CHECKED }

data class Failure(val point: FailurePoint, val kind: FailureKind)

data class SpikeCommand(val stakeId: Long, val amountWei: BigInteger, val failure: Failure? = null)

data class RowCounts(val stake: Int, val journal: Int, val job: Int)

/** [seenInside]는 던지기 직전에 트랜잭션 안에서 본 행 수다. 아무것도 쓰지 않고 실패한 경우를 걸러낸다. */
class InjectedRuntimeFailure(val seenInside: RowCounts) : RuntimeException("injected runtime failure")

/** Java의 검사 예외에 해당한다. */
class InjectedCheckedFailure(val seenInside: RowCounts) : Exception("injected checked failure")

data class DbSession(val backendPid: Int, val transactionId: String)

data class TransactionTrace(val active: Boolean, val jpa: DbSession, val jdbc: DbSession)

/** 같은 트랜잭션인지 기록하는 탐침. 호출자의 flush 누락을 가리지 않도록 JPA 쿼리 대신 연결을 직접 쓴다. */
@Component
class TransactionProbe(
    private val entityManager: EntityManager,
    private val jdbcClient: JdbcClient,
) {
    fun trace(): TransactionTrace = TransactionTrace(
        active = TransactionSynchronizationManager.isActualTransactionActive(),
        jpa = entityManager.unwrap(Session::class.java).doReturningWork(ReadDbSession),
        jdbc = jdbcClient.sql(SESSION_SQL).query { rows, _ -> DbSession(rows.getInt(1), rows.getString(2)) }.single(),
    )

    fun rowCounts(stakeId: Long): RowCounts =
        jdbcClient.sql(COUNTS_SQL).params(stakeId, stakeId, stakeId)
            .query { rows, _ -> RowCounts(rows.getInt(1), rows.getInt(2), rows.getInt(3)) }
            .single()

    // 람다로 쓰면 Hibernate의 checker 애너테이션이 추론 타입에 섞여 Kotlin 2.4 컴파일이 실패한다.
    private object ReadDbSession : ReturningWork<DbSession> {
        override fun execute(connection: Connection): DbSession =
            connection.createStatement().use { statement ->
                statement.executeQuery(SESSION_SQL).use { rows ->
                    rows.next()
                    DbSession(rows.getInt(1), rows.getString(2))
                }
            }
    }

    companion object {
        private const val SESSION_SQL = "select pg_backend_pid(), pg_current_xact_id()::text"
        const val COUNTS_SQL = """
            select (select count(*) from spike_stake where id = ?),
                   (select count(*) from spike_journal where stake_id = ?),
                   (select count(*) from spike_job where stake_id = ?)
        """
    }
}

package io.github.byuntil.epoch.spike

import io.github.byuntil.epoch.PostgresTestConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.math.BigInteger
import java.sql.DriverManager
import java.util.concurrent.atomic.AtomicLong

/**
 * R06 최소 검증. 테스트 자체의 롤백이 결과를 가리지 않도록 @Transactional을 붙이지 않고,
 * 결과는 커넥션 풀 밖에서 새로 연 연결로 확인한다.
 */
@SpringBootTest
@Import(PostgresTestConfiguration::class)
class SharedTransactionTest @Autowired constructor(
    private val service: SharedTransactionSpikeService,
    private val connectionDetails: JdbcConnectionDetails,
) {
    @Test
    fun `JPA와 JDBC 쓰기가 같은 트랜잭션에서 함께 커밋된다`() {
        val stakeId = nextId.incrementAndGet()

        val trace = service.place(SpikeCommand(stakeId, AMOUNT))

        assertTrue(trace.active)
        assertEquals(trace.jpa, trace.jdbc)
        assertEquals(RowCounts(1, 1, 1), committedRows(stakeId))
    }

    @ParameterizedTest
    @MethodSource("failures")
    fun `중간에 실패하면 아무것도 남지 않는다`(failure: Failure) {
        val stakeId = nextId.incrementAndGet()
        val command = SpikeCommand(stakeId, AMOUNT, failure)

        val seenInside = when (failure.kind) {
            FailureKind.RUNTIME -> assertThrows(InjectedRuntimeFailure::class.java) { service.place(command) }.seenInside
            FailureKind.CHECKED -> assertThrows(InjectedCheckedFailure::class.java) { service.place(command) }.seenInside
        }

        val expectedInside = when (failure.point) {
            FailurePoint.AFTER_JPA_FLUSH -> RowCounts(1, 0, 0)
            FailurePoint.AFTER_JDBC_JOURNAL -> RowCounts(1, 1, 0)
            FailurePoint.BEFORE_COMPLETION -> RowCounts(1, 1, 1)
        }
        assertEquals(expectedInside, seenInside, "실패 직전까지는 실제로 기록되어 있어야 한다")
        assertEquals(RowCounts(0, 0, 0), committedRows(stakeId))
    }

    private fun committedRows(stakeId: Long): RowCounts =
        DriverManager.getConnection(
            connectionDetails.jdbcUrl,
            connectionDetails.username,
            connectionDetails.password,
        ).use { connection ->
            connection.prepareStatement(TransactionProbe.COUNTS_SQL).use { statement ->
                (1..3).forEach { statement.setLong(it, stakeId) }
                statement.executeQuery().use { rows ->
                    rows.next()
                    RowCounts(rows.getInt(1), rows.getInt(2), rows.getInt(3))
                }
            }
        }

    companion object {
        private val AMOUNT = BigInteger("32000000000000000000")
        private val nextId = AtomicLong()

        @JvmStatic
        fun failures(): List<Failure> =
            FailurePoint.entries.flatMap { point -> FailureKind.entries.map { kind -> Failure(point, kind) } }
    }
}

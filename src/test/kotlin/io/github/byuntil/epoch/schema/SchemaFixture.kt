package io.github.byuntil.epoch.schema

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.simple.JdbcClient
import java.math.BigDecimal
import java.sql.SQLException
import java.util.UUID

/** 소수나 초과 자릿수가 드라이버에서 바뀌지 않도록 금액을 문자열로 받아 DB에서 numeric으로 바꾼다. */
class SchemaFixture(private val jdbc: JdbcClient) {
    fun member(subject: String = "test:${UUID.randomUUID()}"): Long =
        jdbc.sql("INSERT INTO member (subject, role, status) VALUES (:subject, 'USER', 'ACTIVE') RETURNING id")
            .param("subject", subject)
            .query(Long::class.java).single()

    fun pool(
        capacity: String = ETH_32,
        collected: String = "0",
        phase: String = "OPEN",
        network: String = "SIM",
    ): Long =
        jdbc.sql(
            """
            INSERT INTO pool (network, phase, capacity, collected, closes_at, policy)
            VALUES (:network, :phase, CAST(:capacity AS numeric), CAST(:collected AS numeric), now(), 'v1')
            RETURNING id
            """,
        )
            .param("network", network).param("phase", phase).param("capacity", capacity).param("collected", collected)
            .query(Long::class.java).single()

    fun account(
        kind: String,
        normalSide: String,
        ownerKey: String,
        memberId: Long? = null,
        poolId: Long? = null,
        network: String = "SIM",
        asset: String = "ETH",
    ): Long =
        jdbc.sql(
            """
            INSERT INTO account (network, asset, kind, normal_side, member_id, pool_id, owner_key)
            VALUES (:network, :asset, :kind, :side, CAST(:member AS bigint), CAST(:pool AS bigint), :owner)
            RETURNING id
            """,
        )
            .param("network", network).param("asset", asset).param("kind", kind).param("side", normalSide)
            .param("member", memberId).param("pool", poolId).param("owner", ownerKey)
            .query(Long::class.java).single()

    fun wallet(network: String = "SIM", asset: String = "ETH"): Long =
        account("ASSET_WALLET", "DEBIT", "HOUSE", network = network, asset = asset)

    fun capital(network: String = "SIM", asset: String = "ETH"): Long =
        account("EQUITY_CAPITAL", "CREDIT", "HOUSE", network = network, asset = asset)

    fun balance(accountId: Long, amount: String) {
        jdbc.sql("INSERT INTO balance (account_id, amount) VALUES (:account, CAST(:amount AS numeric))")
            .param("account", accountId).param("amount", amount).update()
    }

    fun journal(
        debitId: Long,
        creditId: Long,
        amount: String = ETH_32,
        businessKey: String = "test:${UUID.randomUUID()}",
        kind: String = "CAPITAL",
        reversalOf: Long? = null,
        network: String = "SIM",
        asset: String = "ETH",
    ): Long =
        jdbc.sql("$JOURNAL_INSERT RETURNING id")
            .param("network", network).param("asset", asset).param("key", businessKey).param("kind", kind)
            .param("debit", debitId).param("credit", creditId).param("amount", amount)
            .param("reversal", reversalOf)
            .query(Long::class.java).single()

    fun adjustment(
        poolId: Long,
        releaseStatus: String = "NOT_NEEDED",
        expectedRunVersion: Long = 0,
        discrepancyId: Long? = null,
    ): Long =
        jdbc.sql(
            """
            INSERT INTO settlement_adjustment
                (pool_id, day, run_id, discrepancy_id, expected_run_version, release_status, reason, status, actor, audit_id)
            VALUES (:pool, DATE '2026-12-25', 1, CAST(:discrepancy AS bigint), :version, :release, 'test', 'TEST', 'test', 1)
            RETURNING id
            """,
        )
            .param("pool", poolId).param("discrepancy", discrepancyId)
            .param("version", expectedRunVersion).param("release", releaseStatus)
            .query(Long::class.java).single()

    fun adjustmentItem(
        adjustmentId: Long,
        memberId: Long,
        delta: String,
        reversalJournalId: Long? = null,
        newJournalId: Long? = null,
    ) {
        jdbc.sql(
            """
            INSERT INTO adjustment_item (adjustment_id, member_id, delta_amount, reversal_journal_id, new_journal_id)
            VALUES (:adjustment, :member, CAST(:delta AS numeric), CAST(:reversal AS bigint), CAST(:new AS bigint))
            """,
        )
            .param("adjustment", adjustmentId).param("member", memberId).param("delta", delta)
            .param("reversal", reversalJournalId).param("new", newJournalId)
            .update()
    }

    fun amount(sql: String, id: Any): BigDecimal =
        jdbc.sql(sql).param("id", id).query(BigDecimal::class.java).single()

    fun assertRejected(constraint: String, description: String = constraint, insert: () -> Unit) {
        val failure = attempt { assertThrows(DataAccessException::class.java, { insert() }, description) }
        assertEquals(constraint, violatedConstraint(failure), description)
    }

    /** PostgreSQL은 문장이 실패하면 트랜잭션을 중단하므로, 한 테스트에서 거절을 여러 번 확인하려면 저장점이 필요하다. */
    fun <T> attempt(action: () -> T): T {
        jdbc.sql("SAVEPOINT attempt").update()
        try {
            return action()
        } finally {
            jdbc.sql("ROLLBACK TO SAVEPOINT attempt").update()
            jdbc.sql("RELEASE SAVEPOINT attempt").update()
        }
    }

    companion object {
        const val ETH_32 = "32000000000000000000"

        val MAX_WEI = "9".repeat(38)
        val OVER_MAX_WEI = "1" + "0".repeat(38)

        const val JOURNAL_COLUMNS =
            "network, asset, business_key, group_id, kind, debit_id, credit_id, amount, occurred_at, reversal_of, source_ref"
        const val JOURNAL_VALUES =
            ":network, :asset, :key, 1, :kind, :debit, :credit, CAST(:amount AS numeric), now(), CAST(:reversal AS bigint), 'test'"
        const val JOURNAL_INSERT = "INSERT INTO journal ($JOURNAL_COLUMNS) VALUES ($JOURNAL_VALUES)"

        fun sqlFailure(failure: Throwable): SQLException =
            generateSequence(failure) { it.cause }.filterIsInstance<SQLException>().first()

        fun violatedConstraint(failure: Throwable): String? =
            Regex("constraint \"([^\"]+)\"").find(sqlFailure(failure).message.orEmpty())?.groupValues?.get(1)
    }
}

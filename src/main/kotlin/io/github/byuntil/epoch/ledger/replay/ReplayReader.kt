package io.github.byuntil.epoch.ledger.replay

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.math.BigInteger

data class JournalTotals(val debit: BigInteger, val credit: BigInteger)

/** [balance]가 null이면 잔액 행이 없는 계정이다. */
data class StoredAccount(
    val id: Long,
    val network: String,
    val asset: String,
    val normalSide: String,
    val balance: BigInteger?,
)

/** 전기 경로의 코드를 쓰지 않고 테이블을 직접 읽는다. */
@Repository
class ReplayReader(private val jdbc: JdbcClient) {
    fun journalTotals(): Map<Long, JournalTotals> =
        jdbc.sql(
            """
            SELECT account_id, sum(debit) AS debit, sum(credit) AS credit
            FROM (
                SELECT debit_id AS account_id, amount::numeric AS debit, 0::numeric AS credit FROM journal
                UNION ALL
                SELECT credit_id, 0::numeric, amount::numeric FROM journal
            ) entry
            GROUP BY account_id
            """,
        ).query { row, _ ->
            row.getLong("account_id") to JournalTotals(
                debit = row.getBigDecimal("debit").toBigIntegerExact(),
                credit = row.getBigDecimal("credit").toBigIntegerExact(),
            )
        }.list().toMap()

    fun accounts(): List<StoredAccount> =
        jdbc.sql(
            """
            SELECT a.id, a.network, a.asset, a.normal_side, b.amount
            FROM account a LEFT JOIN balance b ON b.account_id = a.id
            ORDER BY a.id
            """,
        ).query { row, _ ->
            StoredAccount(
                id = row.getLong("id"),
                network = row.getString("network"),
                asset = row.getString("asset"),
                normalSide = row.getString("normal_side"),
                balance = row.getBigDecimal("amount")?.toBigIntegerExact(),
            )
        }.list()
}

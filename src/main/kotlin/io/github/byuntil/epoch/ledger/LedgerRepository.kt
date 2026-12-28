package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.MemberId
import io.github.byuntil.epoch.common.Money
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.common.PoolId
import io.github.byuntil.epoch.common.PositiveMoney
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.math.BigInteger
import java.sql.ResultSet
import java.time.OffsetDateTime
import java.time.ZoneOffset

@Repository
class LedgerRepository(private val jdbc: JdbcClient) {
    fun findAccount(id: AccountId): Account? =
        jdbc.sql("SELECT $ACCOUNT_COLUMNS FROM account WHERE id = :id")
            .param("id", id.value)
            .query { row, _ -> account(row) }.optional().orElse(null)

    fun findAccount(network: Network, asset: Asset, kind: AccountKind, ownerKey: String): Account? =
        jdbc.sql(
            """
            SELECT $ACCOUNT_COLUMNS FROM account
            WHERE network = :network AND asset = :asset AND kind = :kind AND owner_key = :owner
            """,
        )
            .param("network", network.name).param("asset", asset.name)
            .param("kind", kind.name).param("owner", ownerKey)
            .query { row, _ -> account(row) }.optional().orElse(null)

    /**
     * 같은 계정이 이미 있으면 null을 돌려준다. 다른 트랜잭션이 같은 계정을 만드는 중이면 끝날 때까지 기다린다.
     * 유일 제약 예외로 처리하면 PostgreSQL이 트랜잭션을 중단해 기존 계정을 조회할 수 없다.
     */
    fun insertAccountIfAbsent(command: OpenAccountCommand): Account? =
        jdbc.sql(
            """
            INSERT INTO account (network, asset, kind, normal_side, member_id, pool_id, owner_key)
            VALUES (:network, :asset, :kind, :side, CAST(:member AS bigint), CAST(:pool AS bigint), :owner)
            ON CONFLICT (network, asset, kind, owner_key) DO NOTHING
            RETURNING $ACCOUNT_COLUMNS
            """,
        )
            .param("network", command.network.name).param("asset", command.asset.name)
            .param("kind", command.kind.name).param("side", command.kind.normalSide.name)
            .param("member", command.memberId?.value).param("pool", command.poolId?.value)
            .param("owner", command.ownerKey)
            .query { row, _ -> account(row) }.optional().orElse(null)

    fun insertZeroBalance(accountId: AccountId) {
        jdbc.sql("INSERT INTO balance (account_id, amount) VALUES (:account, 0)")
            .param("account", accountId.value).update()
    }

    /** 잠그지 않고 읽는다. */
    fun findBalance(accountId: AccountId): Balance? =
        jdbc.sql(
            """
            SELECT b.account_id, a.asset, b.amount, b.version
            FROM balance b JOIN account a ON a.id = b.account_id
            WHERE b.account_id = :account
            """,
        )
            .param("account", accountId.value)
            .query { row, _ -> balance(row) }.optional().orElse(null)

    /** 차변과 대변이 뒤바뀌어도 두 거래가 같은 순서로 잠금을 얻는다. */
    fun lockBalances(debitId: AccountId, creditId: AccountId): Map<AccountId, Balance> =
        jdbc.sql(
            """
            SELECT b.account_id, a.asset, b.amount, b.version
            FROM balance b JOIN account a ON a.id = b.account_id
            WHERE b.account_id IN (:debit, :credit)
            ORDER BY b.account_id
            FOR UPDATE OF b
            """,
        )
            .param("debit", debitId.value).param("credit", creditId.value)
            .query { row, _ -> balance(row) }.list().associateBy { it.accountId }

    fun updateBalance(current: Balance, next: Money) {
        val updated = jdbc.sql(
            """
            UPDATE balance
            SET amount = :amount, version = version + 1, updated_at = clock_timestamp()
            WHERE account_id = :account AND version = :version AND amount = :previous
            """,
        )
            .param("amount", next.amount.toBigDecimal())
            .param("account", current.accountId.value).param("version", current.version)
            .param("previous", current.amount.amount.toBigDecimal()).update()
        check(updated == 1) { "잠근 잔액을 갱신할 수 없다: ${current.accountId}" }
    }

    fun findJournal(id: JournalId): Journal? =
        jdbc.sql("SELECT $JOURNAL_COLUMNS FROM journal WHERE id = :id")
            .param("id", id.value)
            .query { row, _ -> journal(row) }.optional().orElse(null)

    fun findJournal(network: Network, businessKey: String): Journal? =
        jdbc.sql("SELECT $JOURNAL_COLUMNS FROM journal WHERE network = :network AND business_key = :key")
            .param("network", network.name).param("key", businessKey)
            .query { row, _ -> journal(row) }.optional().orElse(null)

    fun findReversalOf(originalId: JournalId): Journal? =
        jdbc.sql("SELECT $JOURNAL_COLUMNS FROM journal WHERE reversal_of = :original")
            .param("original", originalId.value)
            .query { row, _ -> journal(row) }.optional().orElse(null)

    fun nextGroupId(): JournalGroupId =
        JournalGroupId(jdbc.sql("SELECT nextval('journal_group_id_seq')").query(Long::class.java).single())

    /** 다른 요청이 같은 업무 키를 먼저 기록하면 트랜잭션을 유지한 채 null을 반환한다. */
    fun insertJournal(journal: NewJournal): Journal? =
        jdbc.sql(
            """
            INSERT INTO journal (network, asset, business_key, group_id, kind, debit_id, credit_id, amount,
                                 occurred_at, reversal_of, source_ref)
            VALUES (:network, :asset, :key, :group, :kind, :debit, :credit, :amount,
                    :occurredAt, CAST(:reversalOf AS bigint), :sourceRef)
            ON CONFLICT (network, business_key) DO NOTHING
            RETURNING $JOURNAL_COLUMNS
            """,
        )
            .param("network", journal.network.name).param("asset", journal.amount.asset.name)
            .param("key", journal.businessKey).param("group", journal.groupId.value).param("kind", journal.kind.name)
            .param("debit", journal.debitId.value).param("credit", journal.creditId.value)
            .param("amount", journal.amount.amount.toBigDecimal())
            .param("occurredAt", journal.occurredAt.atOffset(ZoneOffset.UTC))
            .param("reversalOf", journal.reversalOf?.value).param("sourceRef", journal.sourceRef)
            .query { row, _ -> journal(row) }.optional().orElse(null)

    private fun account(row: ResultSet) = Account(
        id = AccountId(row.getLong("id")),
        network = Network.valueOf(row.getString("network")),
        asset = Asset.valueOf(row.getString("asset")),
        kind = AccountKind.valueOf(row.getString("kind")),
        memberId = row.getNullableLong("member_id")?.let(::MemberId),
        poolId = row.getNullableLong("pool_id")?.let(::PoolId),
    )

    private fun balance(row: ResultSet) = Balance(
        accountId = AccountId(row.getLong("account_id")),
        amount = Money(Asset.valueOf(row.getString("asset")), row.getWei("amount")),
        version = row.getLong("version"),
    )

    private fun journal(row: ResultSet) = Journal(
        id = JournalId(row.getLong("id")),
        network = Network.valueOf(row.getString("network")),
        businessKey = row.getString("business_key"),
        groupId = JournalGroupId(row.getLong("group_id")),
        kind = JournalKind.valueOf(row.getString("kind")),
        debitId = AccountId(row.getLong("debit_id")),
        creditId = AccountId(row.getLong("credit_id")),
        amount = PositiveMoney(Asset.valueOf(row.getString("asset")), row.getWei("amount")),
        occurredAt = row.getObject("occurred_at", OffsetDateTime::class.java).toInstant(),
        reversalOf = row.getNullableLong("reversal_of")?.let(::JournalId),
        sourceRef = row.getString("source_ref"),
    )

    // getLong은 NULL을 0으로 돌려준다.
    private fun ResultSet.getNullableLong(column: String): Long? = getLong(column).takeUnless { wasNull() }

    private fun ResultSet.getWei(column: String): BigInteger = getBigDecimal(column).toBigIntegerExact()

    private companion object {
        const val ACCOUNT_COLUMNS = "id, network, asset, kind, member_id, pool_id"
        const val JOURNAL_COLUMNS =
            "id, network, asset, business_key, group_id, kind, debit_id, credit_id, amount, occurred_at, " +
                    "reversal_of, source_ref"
    }
}

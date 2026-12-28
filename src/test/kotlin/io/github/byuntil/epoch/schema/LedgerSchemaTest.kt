package io.github.byuntil.epoch.schema

import io.github.byuntil.epoch.PostgresTestConfiguration
import io.github.byuntil.epoch.schema.SchemaFixture.Companion.ETH_32
import io.github.byuntil.epoch.schema.SchemaFixture.Companion.JOURNAL_COLUMNS
import io.github.byuntil.epoch.schema.SchemaFixture.Companion.JOURNAL_VALUES
import io.github.byuntil.epoch.schema.SchemaFixture.Companion.MAX_WEI
import io.github.byuntil.epoch.schema.SchemaFixture.Companion.OVER_MAX_WEI
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal

@SpringBootTest
@Import(PostgresTestConfiguration::class)
@Transactional
class LedgerSchemaTest @Autowired constructor(private val jdbc: JdbcClient) {
    private val db = SchemaFixture(jdbc)

    @Test
    fun `A8 업무 테이블은 8개이고 미룬 테이블은 없다`() {
        val tables = jdbc.sql(
            """
            SELECT table_name FROM information_schema.tables
            WHERE table_schema = 'public' AND table_name NOT LIKE 'spike\_%' AND table_name <> 'flyway_schema_history'
            """,
        ).query(String::class.java).list().toSet()

        assertEquals(TABLES, tables)
    }

    @Test
    fun `A8 대리키 5개만 GENERATED ALWAYS이고 직접 넣은 ID는 거절된다`() {
        val identityColumns = jdbc.sql(
            """
            SELECT c.relname || '.' || a.attname FROM pg_attribute a JOIN pg_class c ON c.oid = a.attrelid
            WHERE c.relnamespace = 'public'::regnamespace AND a.attidentity = 'a'
            """,
        ).query(String::class.java).list().toSet()
        assertEquals(
            setOf("member.id", "pool.id", "account.id", "journal.id", "settlement_adjustment.id"),
            identityColumns,
        )

        val failure = db.attempt {
            assertThrows(DataAccessException::class.java) {
                jdbc.sql("INSERT INTO member (id, subject, role, status) VALUES (1, 'fixed', 'USER', 'ACTIVE')").update()
            }
        }
        assertEquals("428C9", SchemaFixture.sqlFailure(failure).sqlState)
    }

    @Test
    fun `A8 32 ETH를 저장하고 다시 읽어도 1 wei도 달라지지 않는다`() {
        val expected = BigDecimal(ETH_32)
        val pool = db.pool(capacity = ETH_32, collected = ETH_32)
        val wallet = db.wallet()
        db.balance(wallet, ETH_32)
        val journal = db.journal(wallet, db.capital(), ETH_32)
        riskBudget(capital = ETH_32, loss = ETH_32)

        assertEquals(expected, db.amount("SELECT capacity FROM pool WHERE id = :id", pool))
        assertEquals(expected, db.amount("SELECT collected FROM pool WHERE id = :id", pool))
        assertEquals(expected, db.amount("SELECT amount FROM balance WHERE account_id = :id", wallet))
        assertEquals(expected, db.amount("SELECT amount FROM journal WHERE id = :id", journal))
        assertEquals(expected, db.amount("SELECT capital FROM risk_budget WHERE network = :id", "SIM"))
        assertEquals(expected, db.amount("SELECT loss FROM risk_budget WHERE network = :id", "SIM"))
    }

    @Test
    fun `A8 NULL은 계약에서 선택으로 정한 컬럼에만 허용된다`() {
        val nullable = jdbc.sql(
            """
            SELECT table_name || '.' || column_name FROM information_schema.columns
            WHERE table_schema = 'public' AND table_name IN (:tables) AND is_nullable = 'YES'
            """,
        ).param("tables", TABLES).query(String::class.java).list().toSet()

        assertEquals(
            setOf(
                "account.member_id", "account.pool_id",
                "pool.sealed_at", "pool.event_key", "pool.hold_reason",
                "journal.reversal_of",
                "settlement_adjustment.discrepancy_id",
                "adjustment_item.reversal_journal_id", "adjustment_item.new_journal_id",
            ),
            nullable,
        )
    }

    @Test
    fun `A8 외래키는 삭제나 수정을 연쇄하지 않는다`() {
        val actions = jdbc.sql(
            """
            SELECT DISTINCT confdeltype::text || confupdtype::text FROM pg_constraint
            WHERE contype = 'f' AND conrelid IN (SELECT oid FROM pg_class WHERE relname IN (:tables))
            """,
        ).param("tables", TABLES).query(String::class.java).list()

        assertEquals(listOf("aa"), actions)
    }

    @Test
    fun `A8 고객 subject 중복과 풀 모집 범위 위반을 거절한다`() {
        db.member("same")
        db.assertRejected("uq_member_subject") { db.member("same") }

        db.pool(collected = ETH_32)
        db.assertRejected("ck_pool_collected") { db.pool(collected = "32000000000000000001") }
        db.assertRejected("ck_money_wei") { db.pool(collected = "-1") }
        db.assertRejected("ck_pool_phase") { db.pool(phase = "UNKNOWN") }
        db.pool(network = "HOODI")
        db.assertRejected("ck_pool_network") { db.pool(network = "MAINNET") }
    }

    @Test
    fun `A8 풀 용량은 32 ETH로 고정된다`() {
        val gweiMistakenForWei = "32000000000"
        for (capacity in listOf("0", gweiMistakenForWei, "31999999999999999999", "32000000000000000001")) {
            db.assertRejected("ck_pool_capacity", "용량 $capacity") { db.pool(capacity = capacity) }
        }
    }

    @Test
    fun `A8 위험예산은 허용된 대사 상태와 0 이상 미확정 건수만 받는다`() {
        for (status in listOf("PASS", "FAIL", "UNKNOWN")) {
            db.attempt { riskBudget(reconStatus = status) }
        }
        db.assertRejected("ck_risk_budget_recon_status") { riskBudget(reconStatus = "PENDING") }
        db.assertRejected("ck_risk_budget_wallet_unconfirmed_count") { riskBudget(unconfirmed = -1) }
        db.assertRejected("ck_risk_budget_network") { riskBudget(network = "MAINNET") }
        db.assertRejected("ck_money_wei") { riskBudget(capital = "-1") }
        db.assertRejected("ck_money_wei") { riskBudget(loss = "1.5") }
        riskBudget()
        db.assertRejected("pk_risk_budget") { riskBudget() }
    }

    @Test
    fun `A9 잔액은 0과 최댓값을 받고 음수·초과·소수·비유한 값을 거절한다`() {
        val wallet = db.wallet()
        for (allowed in listOf("0", "1", MAX_WEI)) {
            db.attempt {
                db.balance(wallet, allowed)
                assertEquals(BigDecimal(allowed), db.amount("SELECT amount FROM balance WHERE account_id = :id", wallet))
            }
        }
        for (rejected in listOf("-1", OVER_MAX_WEI, "1.5", "0.1", "NaN", "Infinity")) {
            db.assertRejected("ck_money_wei", "잔액 $rejected") { db.balance(wallet, rejected) }
        }
    }

    @Test
    fun `A9 잔액은 존재하는 계정마다 한 행이다`() {
        val wallet = db.wallet()
        db.balance(wallet, "0")
        db.assertRejected("pk_balance") { db.balance(wallet, "0") }
        db.assertRejected("fk_balance_account") { db.balance(-1, "0") }
    }

    @Test
    fun `A9 기존 잔액을 음수로 갱신할 수 없고 fillfactor는 70이다`() {
        val wallet = db.wallet()
        db.balance(wallet, "1")
        db.assertRejected("ck_money_wei") {
            jdbc.sql("UPDATE balance SET amount = amount - 2 WHERE account_id = :id").param("id", wallet).update()
        }

        val options = jdbc.sql("SELECT array_to_string(reloptions, ',') FROM pg_class WHERE oid = 'balance'::regclass")
            .query(String::class.java).single()
        assertEquals("fillfactor=70", options)
    }

    @Test
    fun `A10 계정 종류마다 정해진 방향과 소유자 조합 하나만 허용된다`() {
        val member = db.member()
        val otherMember = db.member()
        val pool = db.pool()
        val otherPool = db.pool()
        val ownerKeys = listOf(
            "HOUSE", "USER:$member", "POOL:$pool", "POOL:$pool:USER:$member",
            "USER:$otherMember", "POOL:$otherPool", "POOL:$pool:USER:$otherMember", "POOL:$otherPool:USER:$member", "",
        )

        for ((kind, rule) in ACCOUNT_RULES) {
            val accepted = mutableListOf<List<Any?>>()
            for (side in listOf("DEBIT", "CREDIT")) {
                for (memberId in listOf(null, member)) {
                    for (poolId in listOf(null, pool)) {
                        for (ownerKey in ownerKeys) {
                            val combination = listOf(side, memberId, poolId, ownerKey)
                            val failure = db.attempt {
                                try {
                                    db.account(kind, side, ownerKey, memberId, poolId)
                                    null
                                } catch (e: DataAccessException) {
                                    e
                                }
                            }
                            if (failure == null) {
                                accepted += combination
                            } else {
                                assertTrue(
                                    SchemaFixture.violatedConstraint(failure) in ACCOUNT_RULE_CONSTRAINTS,
                                ) { "$kind $combination: ${failure.message}" }
                            }
                        }
                    }
                }
            }
            val expected = when (rule.owner) {
                Owner.HOUSE -> listOf(rule.side, null, null, "HOUSE")
                Owner.USER -> listOf(rule.side, member, null, "USER:$member")
                Owner.POOL -> listOf(rule.side, null, pool, "POOL:$pool")
                Owner.POOL_USER -> listOf(rule.side, member, pool, "POOL:$pool:USER:$member")
            }
            assertEquals(listOf(expected), accepted, kind)
        }
    }

    @Test
    fun `A10 허용 목록 밖의 종류·방향·자산·네트워크와 없는 소유자를 거절한다`() {
        for (network in listOf("SIM", "HOODI")) {
            for (asset in listOf("ETH", "KRW")) db.attempt { db.wallet(network, asset) }
        }
        db.assertRejected("ck_account_kind") { db.account("LIABILITY_OTHER", "CREDIT", "HOUSE") }
        db.assertRejected("ck_account_normal_side") { db.account("ASSET_WALLET", "debit", "HOUSE") }
        db.assertRejected("ck_account_asset") { db.wallet(asset = "BTC") }
        db.assertRejected("ck_account_network") { db.wallet(network = "MAINNET") }
        db.assertRejected("fk_account_member") { db.account("LIABILITY_AVAILABLE", "CREDIT", "USER:-1", memberId = -1) }
        db.assertRejected("fk_account_pool") { db.account("ASSET_VALIDATOR", "DEBIT", "POOL:-1", poolId = -1) }
    }

    @Test
    fun `A10 풀 계정은 풀과 같은 네트워크에만 만들 수 있다`() {
        val member = db.member()
        val hoodiPool = db.pool(network = "HOODI")

        db.assertRejected("fk_account_pool") {
            db.account("ASSET_VALIDATOR", "DEBIT", "POOL:$hoodiPool", poolId = hoodiPool)
        }
        db.assertRejected("fk_account_pool") {
            db.account("LIABILITY_HELD", "CREDIT", "POOL:$hoodiPool:USER:$member", member, hoodiPool)
        }
        db.account("ASSET_VALIDATOR", "DEBIT", "POOL:$hoodiPool", poolId = hoodiPool, network = "HOODI")
    }

    @Test
    fun `A11 같은 네트워크·자산·종류·소유자 계정은 하나다`() {
        db.wallet()
        db.wallet(network = "HOODI")
        db.wallet(asset = "KRW")
        db.assertRejected("uq_account_owner") { db.wallet() }
    }

    @Test
    fun `A12 ETH 전표에는 어느 쪽에도 KRW 계정을 쓸 수 없다`() {
        val ethWallet = db.wallet()
        val ethCapital = db.capital()
        val krwWallet = db.wallet(asset = "KRW")
        val krwCapital = db.capital(asset = "KRW")

        db.assertRejected("fk_journal_debit_account") { db.journal(krwWallet, ethCapital) }
        db.assertRejected("fk_journal_credit_account") { db.journal(ethWallet, krwCapital) }
        db.journal(ethWallet, ethCapital)
    }

    @Test
    fun `A13 한 전표에 두 네트워크의 계정을 섞을 수 없다`() {
        val simWallet = db.wallet()
        val simCapital = db.capital()
        val hoodiWallet = db.wallet(network = "HOODI")
        val hoodiCapital = db.capital(network = "HOODI")

        db.assertRejected("fk_journal_debit_account") { db.journal(hoodiWallet, simCapital) }
        db.assertRejected("fk_journal_credit_account") { db.journal(simWallet, hoodiCapital) }
        db.journal(hoodiWallet, hoodiCapital, network = "HOODI")
    }

    @Test
    fun `A14 전표 금액은 1 wei 이상 정수이고 두 계정은 달라야 한다`() {
        val wallet = db.wallet()
        val capital = db.capital()

        for (allowed in listOf("1", MAX_WEI)) db.attempt { db.journal(wallet, capital, allowed) }
        db.assertRejected("ck_journal_amount_positive") { db.journal(wallet, capital, "0") }
        for (rejected in listOf("-1", "1.5", OVER_MAX_WEI)) {
            db.assertRejected("ck_money_wei", "전표 $rejected") { db.journal(wallet, capital, rejected) }
        }
        db.assertRejected("ck_journal_distinct_accounts") { db.journal(wallet, wallet) }
        db.assertRejected("ck_journal_kind") { db.journal(wallet, capital, kind = "OTHER") }
    }

    @Test
    fun `A14 업무 키는 네트워크 안에서 한 번만 쓰인다`() {
        val wallet = db.wallet()
        val capital = db.capital()
        db.journal(wallet, capital, businessKey = "capital:1")
        db.journal(wallet, capital, businessKey = "capital:2")
        db.journal(db.wallet("HOODI"), db.capital("HOODI"), businessKey = "capital:1", network = "HOODI")

        db.assertRejected("uq_journal_business_key") { db.journal(wallet, capital, businessKey = "capital:1") }
    }

    @Test
    fun `A14 반대 분개는 원전표당 한 번이고 자기 자신을 가리킬 수 없다`() {
        val wallet = db.wallet()
        val capital = db.capital()
        val original = db.journal(wallet, capital)
        db.journal(capital, wallet, kind = "REVERSAL", reversalOf = original)

        db.assertRejected("uq_journal_reversal_of") {
            db.journal(capital, wallet, kind = "REVERSAL", reversalOf = original)
        }
        db.assertRejected("fk_journal_reversal_of") {
            db.journal(capital, wallet, kind = "REVERSAL", reversalOf = -1)
        }
        db.assertRejected("ck_journal_not_self_reversal") {
            jdbc.sql("INSERT INTO journal (id, $JOURNAL_COLUMNS) OVERRIDING SYSTEM VALUE VALUES (-7, $JOURNAL_VALUES)")
                .param("network", "SIM").param("asset", "ETH").param("key", "self").param("kind", "REVERSAL")
                .param("debit", wallet).param("credit", capital).param("amount", "1").param("reversal", -7L)
                .update()
        }
    }

    @Test
    fun `A14 문서의 분개 종류를 모두 저장할 수 있다`() {
        val wallet = db.wallet()
        val capital = db.capital()
        for (kind in GENERAL_KINDS) assertDoesNotThrow({ db.journal(wallet, capital, kind = kind) }, kind)
        for (kind in REVERSAL_KINDS) {
            val original = db.journal(wallet, capital)
            assertDoesNotThrow({ db.journal(capital, wallet, kind = kind, reversalOf = original) }, kind)
        }
    }

    @Test
    fun `M1-3 A3 반대 분개 종류만 원전표를 참조하고 반드시 참조한다`() {
        val wallet = db.wallet()
        val capital = db.capital()
        val original = db.journal(wallet, capital)

        for (kind in REVERSAL_KINDS) {
            db.assertRejected("ck_journal_reversal_kind", "$kind 원전표 없음") { db.journal(capital, wallet, kind = kind) }
        }
        for (kind in GENERAL_KINDS) {
            db.assertRejected("ck_journal_reversal_kind", "$kind 원전표 있음") {
                db.journal(capital, wallet, kind = kind, reversalOf = original)
            }
        }
    }

    private fun riskBudget(
        network: String = "SIM",
        capital: String = "0",
        loss: String = "0",
        unconfirmed: Long = 0,
        reconStatus: String = "UNKNOWN",
    ) {
        jdbc.sql(
            """
            INSERT INTO risk_budget (network, capital, loss, held, wallet_unconfirmed_count, latest_network_recon_status)
            VALUES (:network, CAST(:capital AS numeric), CAST(:loss AS numeric), false, :unconfirmed, :status)
            """,
        )
            .param("network", network).param("capital", capital).param("loss", loss)
            .param("unconfirmed", unconfirmed).param("status", reconStatus)
            .update()
    }

    private enum class Owner { HOUSE, USER, POOL, POOL_USER }

    private data class AccountRule(val side: String, val owner: Owner)

    private companion object {
        val TABLES = setOf(
            "member", "pool", "account", "balance", "journal", "risk_budget", "settlement_adjustment", "adjustment_item",
        )

        val ACCOUNT_RULE_CONSTRAINTS = setOf("ck_account_normal_side", "ck_account_owner")

        val ACCOUNT_RULES = mapOf(
            "ASSET_WALLET" to AccountRule("DEBIT", Owner.HOUSE),
            "ASSET_IN_TRANSIT" to AccountRule("DEBIT", Owner.POOL),
            "ASSET_VALIDATOR" to AccountRule("DEBIT", Owner.POOL),
            "EXPENSE_LOSS" to AccountRule("DEBIT", Owner.HOUSE),
            "LIABILITY_AVAILABLE" to AccountRule("CREDIT", Owner.USER),
            "LIABILITY_RESERVED" to AccountRule("CREDIT", Owner.USER),
            "LIABILITY_HELD" to AccountRule("CREDIT", Owner.POOL_USER),
            "LIABILITY_REWARD_CLAIM" to AccountRule("CREDIT", Owner.POOL_USER),
            "LIABILITY_UNDISTRIBUTED" to AccountRule("CREDIT", Owner.POOL),
            "LIABILITY_QUARANTINE_POOL" to AccountRule("CREDIT", Owner.POOL),
            "LIABILITY_QUARANTINE_HOUSE" to AccountRule("CREDIT", Owner.HOUSE),
            "EQUITY_CAPITAL" to AccountRule("CREDIT", Owner.HOUSE),
            "REVENUE_FEE" to AccountRule("CREDIT", Owner.HOUSE),
        )

        val GENERAL_KINDS = listOf(
            "GRANT", "CAPITAL", "HOLD", "UNHOLD", "RESERVE", "UNRESERVE", "SEND", "CREDIT", "REWARD", "LOSS",
            "QUARANTINE", "RECLASSIFY", "FEE", "EARN", "ADJ_EARN", "WITHDRAW", "RELEASE", "ADJ_RELEASE",
        )

        val REVERSAL_KINDS = listOf("REV_EARN", "REVERSAL")
    }
}

package io.github.byuntil.epoch.ledger.replay

import io.github.byuntil.epoch.AdminDatabase
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.ledger.AccountId
import io.github.byuntil.epoch.ledger.AccountKind
import io.github.byuntil.epoch.ledger.CallerTransaction
import io.github.byuntil.epoch.ledger.JournalKind
import io.github.byuntil.epoch.ledger.LedgerFixture
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.OCCURRED_AT
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.async
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.await
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.eth
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.money
import io.github.byuntil.epoch.ledger.LedgerPostingService
import io.github.byuntil.epoch.ledger.LedgerTestConfiguration
import io.github.byuntil.epoch.ledger.PostCommand
import io.github.byuntil.epoch.ledger.isNew
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.math.BigInteger
import kotlin.properties.Delegates

/** 전표와 잔액을 SQL로 직접 넣어, 전기 경로가 틀려도 재생기의 판정은 따로 확인한다. */
@SpringBootTest
@Import(LedgerTestConfiguration::class)
class LedgerReplayerTest @Autowired constructor(
    private val replayer: LedgerReplayer,
    private val reader: HookedReplayReader,
    private val caller: CallerTransaction,
    private val admin: AdminDatabase,
    private val fixture: LedgerFixture,
    private val service: LedgerPostingService,
) {
    private var wallet by Delegates.notNull<AccountId>()
    private var capital by Delegates.notNull<AccountId>()
    private var available by Delegates.notNull<AccountId>()
    private var held by Delegates.notNull<AccountId>()

    /** 출자 5, 지급 10, 동결 4, 동결의 반대 분개 4를 기록한 상태. 손계산 잔액: 지갑 15, 출자 5, 가용 10, 동결 0. */
    @BeforeEach
    fun setUp() {
        fixture.reset()
        val member = fixture.db.member()
        val pool = fixture.db.pool()
        wallet = fixture.account(AccountKind.ASSET_WALLET, wei = eth(15))
        capital = fixture.account(AccountKind.EQUITY_CAPITAL, wei = eth(5))
        available = fixture.account(AccountKind.LIABILITY_AVAILABLE, member, wei = eth(10))
        held = fixture.account(AccountKind.LIABILITY_HELD, member, pool)
        fixture.account(AccountKind.REVENUE_FEE)

        journal(wallet, capital, 5, "CAPITAL")
        journal(wallet, available, 10, "GRANT")
        val hold = journal(available, held, 4, "HOLD")
        journal(held, available, 4, "REVERSAL", hold)

        val hoodiWallet = fixture.account(AccountKind.ASSET_WALLET, wei = eth(3), network = "HOODI")
        val hoodiCapital = fixture.account(AccountKind.EQUITY_CAPITAL, wei = eth(3), network = "HOODI")
        journal(hoodiWallet, hoodiCapital, 3, "CAPITAL", network = "HOODI")
    }

    @Test
    fun `A15 전표만으로 재구축한 잔액이 저장된 잔액과 모두 같다`() {
        val report = replayer.replay()

        assertEquals(emptyList<BalanceMismatch>(), report.mismatches)
        assertEquals(7, report.accountCount)
        assertEquals(
            setOf(
                Conservation("SIM", "ETH", eth(15), eth(15)),
                Conservation("HOODI", "ETH", eth(3), eth(3)),
            ),
            report.conservation.toSet(),
        )
        assertTrue(report.consistent)
    }

    @Test
    fun `A15 재생은 REPEATABLE READ READ ONLY 트랜잭션에서 실행된다`() {
        replayer.replay()
        assertEquals("repeatable read, read only on", reader.observedTransactionMode())
    }

    @Test
    fun `A15 상위 트랜잭션 안에서 호출해도 자체 스냅샷으로 실행된다`() {
        caller.run { replayer.replay() }
        assertEquals("repeatable read, read only on", reader.observedTransactionMode())
    }

    @Test
    fun `A15 재생 도중 커밋된 전기는 다음 재생부터 보인다`() {
        reader.runAfterFirstRead {
            admin.inTransaction { connection ->
                connection.createStatement().use {
                    it.executeUpdate(
                        """
                        INSERT INTO journal (network, asset, business_key, group_id, kind, debit_id, credit_id, amount,
                                             occurred_at, source_ref)
                        VALUES ('SIM', 'ETH', 'concurrent', 1, 'CAPITAL', ${wallet.value}, ${capital.value}, 1, now(), 't')
                        """,
                    )
                    it.executeUpdate(
                        "UPDATE balance SET amount = amount + 1 WHERE account_id IN (${wallet.value}, ${capital.value})",
                    )
                }
            }
        }

        val during = replayer.replay()
        val after = replayer.replay()

        assertTrue(during.consistent, "$during")
        assertEquals(eth(15), during.debitTotal())
        assertTrue(after.consistent, "$after")
        assertEquals(eth(15) + BigInteger.ONE, after.debitTotal())
    }

    @Test
    fun `A15 재생 도중 다른 연결이 정상 전기를 커밋해도 한 시점의 원장으로 판정한다`() {
        val command = PostCommand(
            Network.SIM, "concurrent", JournalKind.CAPITAL, wallet, capital, money(BigInteger.ONE), OCCURRED_AT, "test",
        )
        reader.runAfterFirstRead {
            assertTrue(async { service.post(command) }.await().isNew())
            assertEquals("${eth(15) + BigInteger.ONE} v1", fixture.state().balances[wallet.value])
        }

        val during = replayer.replay()
        val after = replayer.replay()

        assertTrue(during.consistent, "$during")
        assertEquals(eth(15), during.debitTotal())
        assertTrue(after.consistent, "$after")
        assertEquals(eth(15) + BigInteger.ONE, after.debitTotal())
    }

    @Test
    fun `A16 잔액이 1 wei만 달라도 계정과 차이를 보고한다`() {
        tamper(available, "+ 1")

        val report = replayer.replay()

        assertEquals(
            listOf(BalanceMismatch(available.value, "SIM", "ETH", eth(10), eth(10) + BigInteger.ONE)),
            report.mismatches,
        )
        assertEquals(BigInteger.ONE, report.mismatches.single().difference)
        assertEquals(listOf("SIM"), report.conservation.filterNot { it.balanced }.map { it.network })
        assertFalse(report.consistent)
    }

    @Test
    fun `A16 잔액 행이 없으면 재생 잔액이 0이어도 불일치다`() {
        admin.jdbc.sql("DELETE FROM balance WHERE account_id IN (:ids)")
            .param("ids", listOf(held.value, available.value)).update()

        val report = replayer.replay()

        assertEquals(
            listOf(
                BalanceMismatch(available.value, "SIM", "ETH", eth(10), null),
                BalanceMismatch(held.value, "SIM", "ETH", BigInteger.ZERO, null),
            ),
            report.mismatches,
        )
        assertFalse(report.consistent)
    }

    @Test
    fun `A16 합계가 같은 상쇄 변조도 계정별로 찾는다`() {
        tamper(available, "- 1")
        tamper(capital, "+ 1")

        val report = replayer.replay()

        assertTrue(report.conservation.all { it.balanced }, "합계만 보면 정상이다")
        assertEquals(
            mapOf(available.value to -BigInteger.ONE, capital.value to BigInteger.ONE),
            report.mismatches.associate { it.accountId to it.difference },
        )
        assertFalse(report.consistent)
    }

    @Test
    fun `A16 전표를 재생한 잔액이 음수인 계정을 찾는다`() {
        journal(available, held, 11, "HOLD")

        val negative = replayer.replay().mismatches.single { it.accountId == available.value }

        assertEquals(-eth(1), negative.replayed)
    }

    private fun ReplayReport.debitTotal() = conservation.single { it.network == "SIM" }.debit

    private fun tamper(account: AccountId, change: String) {
        admin.jdbc.sql("UPDATE balance SET amount = amount $change WHERE account_id = :id")
            .param("id", account.value).update()
    }

    private fun journal(
        debit: AccountId,
        credit: AccountId,
        eth: Long,
        kind: String,
        reversalOf: Long? = null,
        network: String = "SIM",
    ): Long =
        fixture.db.journal(
            debit.value, credit.value, eth(eth).toString(), kind = kind, reversalOf = reversalOf, network = network,
        )
}

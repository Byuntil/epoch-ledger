package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.OCCURRED_AT
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.math.BigInteger

/** 전기와 반대 분개 통합 테스트의 공통 준비와 확인. */
@SpringBootTest
@Import(LedgerTestConfiguration::class)
abstract class PostingScenario {
    @Autowired
    protected lateinit var service: LedgerPostingService

    @Autowired
    protected lateinit var repository: HookedLedgerRepository

    @Autowired
    protected lateinit var fixture: LedgerFixture

    protected var member = 0L
    protected var pool = 0L

    @BeforeEach
    fun resetLedger() {
        fixture.reset()
        member = fixture.db.member()
        pool = fixture.db.pool()
    }

    protected fun post(
        kind: JournalKind,
        debit: AccountId,
        credit: AccountId,
        wei: BigInteger,
        key: String = "key:1",
        network: Network = Network.SIM,
        asset: Asset = Asset.ETH,
    ): Outcome =
        service.post(PostCommand(network, key, kind, debit, credit, money(wei, asset), OCCURRED_AT, "test")).toOutcome()

    protected fun reverse(original: JournalId, key: String = "rev:1", network: Network = Network.SIM): Outcome =
        service.reverse(ReverseCommand(network, key, original, OCCURRED_AT, "test")).toOutcome()

    protected fun accepted(outcome: Outcome): Outcome.Accepted {
        assertTrue(outcome is Outcome.Accepted, "전기되어야 한다: $outcome")
        return outcome as Outcome.Accepted
    }

    /** [action]이 [reasons] 가운데 하나로 거절되고 전표, 잔액, 버전이 그대로인지 확인한다. */
    protected fun assertRejected(vararg reasons: Rejection, description: String = "", action: () -> Outcome) {
        val before = fixture.state()
        val outcome = action()
        assertTrue(outcome is Outcome.Rejected && outcome.reason in reasons) { "$description 기대 ${reasons.toList()}: $outcome" }
        assertEquals(before, fixture.state(), description)
    }

    protected fun assertBalance(account: AccountId, wei: BigInteger, version: Long) =
        assertEquals("$wei v$version", fixture.state().balances[account.value], "계정 ${account.value}")
}

package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.eth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import kotlin.properties.Delegates

class LedgerTransactionTest : PostingScenario() {
    @Autowired
    private lateinit var caller: CallerTransaction

    @Autowired
    private lateinit var accounts: AccountOpeningService

    private var wallet by Delegates.notNull<AccountId>()
    private var capital by Delegates.notNull<AccountId>()
    private val feeAccount = OpenAccountCommand(Network.SIM, Asset.ETH, AccountKind.REVENUE_FEE)

    @BeforeEach
    fun openAccounts() {
        wallet = fixture.account(AccountKind.ASSET_WALLET, wei = eth(10))
        capital = fixture.account(AccountKind.EQUITY_CAPITAL, wei = eth(10))
    }

    private fun failAt(point: HookPoint, failure: Exception): (HookPoint) -> Unit = { if (it == point) throw failure }

    @ParameterizedTest
    @MethodSource("failures")
    fun `A6 전기가 중간에 실패하면 전표와 잔액이 모두 그대로다`(point: HookPoint, failure: Exception) {
        val before = fixture.state()

        val thrown = assertThrows(failure.javaClass) {
            repository.withHook(failAt(point, failure)) { post(JournalKind.CAPITAL, wallet, capital, eth(1)) }
        }

        assertEquals(failure, thrown)
        assertEquals(before, fixture.state())
    }

    @ParameterizedTest
    @MethodSource("failures")
    fun `A6 반대 분개가 중간에 실패하면 전표와 잔액이 모두 그대로다`(point: HookPoint, failure: Exception) {
        val original = accepted(post(JournalKind.CAPITAL, wallet, capital, eth(1)))
        val before = fixture.state()

        val thrown = assertThrows(failure.javaClass) {
            repository.withHook(failAt(point, failure)) { reverse(original.journalId) }
        }

        assertEquals(failure, thrown)
        assertEquals(before, fixture.state())
    }

    @Test
    fun `A7 상위 업무가 실패하면 이미 끝난 전기도 함께 롤백된다`() {
        for (failure in listOf(InjectedRuntimeFailure(), InjectedCheckedFailure())) {
            val before = fixture.state()

            val thrown = assertThrows(failure.javaClass) {
                caller.run {
                    accounts.open(feeAccount)
                    val posted = accepted(post(JournalKind.CAPITAL, wallet, capital, eth(1)))
                    assertNotNull(repository.findJournal(posted.journalId))
                    assertEquals(eth(11), repository.findBalance(wallet)?.amount?.amount)
                    throw failure
                }
            }

            assertEquals(failure, thrown)
            assertEquals(before, fixture.state())
        }
    }

    @Test
    fun `A7 정상 거절은 상위 업무의 커밋을 막지 않는다`() {
        accepted(post(JournalKind.CAPITAL, wallet, capital, eth(1)))

        val outcome = caller.run {
            accounts.open(feeAccount)
            post(JournalKind.CAPITAL, wallet, capital, eth(2))
        }

        assertEquals(Outcome.Rejected(Rejection.KEY_CONFLICT), outcome)
        assertEquals(3, fixture.state().accounts.size)
        assertEquals(1, fixture.state().journals.size)
    }

    companion object {
        @JvmStatic
        fun failures(): List<Array<Any>> =
            listOf(HookPoint.BEFORE_JOURNAL, HookPoint.AFTER_JOURNAL).flatMap { point ->
                listOf(arrayOf(point, InjectedRuntimeFailure()), arrayOf(point, InjectedCheckedFailure()))
            }
    }
}

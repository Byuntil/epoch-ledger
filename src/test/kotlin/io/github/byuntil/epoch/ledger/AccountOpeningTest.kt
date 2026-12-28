package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.MemberId
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.common.PoolId
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.async
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.await
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.eth
import io.github.byuntil.epoch.schema.SchemaFixture
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.dao.DataAccessException
import java.math.BigInteger

@SpringBootTest
@Import(LedgerTestConfiguration::class)
class AccountOpeningTest @Autowired constructor(
    private val service: AccountOpeningService,
    private val repository: HookedLedgerRepository,
    private val fixture: LedgerFixture,
) {
    private val wallet = OpenAccountCommand(Network.SIM, Asset.ETH, AccountKind.ASSET_WALLET)

    @BeforeEach
    fun reset() = fixture.reset()

    @Test
    fun `A8 13종 계정을 규칙에 맞는 소유자로 열면 0원 잔액이 함께 생긴다`() {
        val member = MemberId(fixture.db.member())
        for (network in Network.entries) {
            val pool = PoolId(fixture.db.pool(network = network.name))
            for (kind in AccountKind.entries) {
                val opened = service.open(
                    OpenAccountCommand(
                        network, Asset.ETH, kind,
                        memberId = member.takeIf { kind.ownedByMember },
                        poolId = pool.takeIf { kind.ownedByPool },
                    ),
                )
                assertEquals(kind, opened.account.kind)
                assertEquals(network, opened.account.network)
                assertEquals(BigInteger.ZERO, opened.balance.amount.amount)
                assertEquals(0, opened.balance.version)
            }
        }
        val state = fixture.state()
        assertEquals(26, state.accounts.size)
        assertEquals(List(26) { "0 v0" }, state.balances.values.toList())
    }

    @Test
    fun `A8 이미 있는 계정을 다시 열면 현재 잔액과 버전을 그대로 돌려준다`() {
        val existing = fixture.account(AccountKind.ASSET_WALLET, wei = eth(7))
        val before = fixture.state()

        val opened = service.open(wallet)

        assertEquals(existing, opened.account.id)
        assertEquals(eth(7), opened.balance.amount.amount)
        assertEquals(before, fixture.state())
    }

    @Test
    fun `A8 같은 계정을 동시에 열어도 한 계정을 함께 돌려받는다`() {
        val pause = Pause()
        val first = async {
            repository.withHook({ if (it == HookPoint.BEFORE_ZERO_BALANCE) pause.stopHere() }) { service.open(wallet) }
        }
        pause.awaitReached(first)
        val second = async { service.open(wallet) }
        fixture.awaitBlocked(listOf(second))
        pause.release()

        assertEquals(first.await(), second.await())
        assertEquals(1, fixture.state().accounts.size)
        assertEquals(listOf("0 v0"), fixture.state().balances.values.toList())
    }

    @Test
    fun `A8 ETH가 아닌 자산과 규칙에 어긋난 소유자는 만들지 않고 거절한다`() {
        val member = MemberId(1)
        val pool = PoolId(1)
        assertThrows(IllegalArgumentException::class.java) { wallet.copy(asset = Asset.KRW) }
        for (kind in AccountKind.entries) {
            for (memberId in listOf(null, member)) {
                for (poolId in listOf(null, pool)) {
                    if ((memberId != null) == kind.ownedByMember && (poolId != null) == kind.ownedByPool) continue
                    assertThrows(IllegalArgumentException::class.java, {
                        OpenAccountCommand(Network.SIM, Asset.ETH, kind, memberId, poolId)
                    }, "$kind $memberId $poolId")
                }
            }
        }
    }

    @Test
    fun `A8 없는 고객이나 다른 네트워크의 풀로는 계정이 남지 않는다`() {
        val hoodiPool = PoolId(fixture.db.pool(network = "HOODI"))
        val before = fixture.state()

        val missingMember = assertThrows(DataAccessException::class.java) {
            service.open(
                OpenAccountCommand(Network.SIM, Asset.ETH, AccountKind.LIABILITY_AVAILABLE, memberId = MemberId(999)),
            )
        }
        val otherNetwork = assertThrows(DataAccessException::class.java) {
            service.open(OpenAccountCommand(Network.SIM, Asset.ETH, AccountKind.ASSET_VALIDATOR, poolId = hoodiPool))
        }

        assertEquals("fk_account_member", SchemaFixture.violatedConstraint(missingMember))
        assertEquals("fk_account_pool", SchemaFixture.violatedConstraint(otherNetwork))
        assertEquals(before, fixture.state())
    }

    @Test
    fun `A8 잔액 행이 없는 기존 계정은 0원으로 채우지 않고 실패한다`() {
        fixture.db.wallet()
        val before = fixture.state()

        assertThrows(IllegalStateException::class.java) { service.open(wallet) }

        assertEquals(before, fixture.state())
    }

    @Test
    fun `A6 계정 삽입 뒤 잔액 생성 전에 실패하면 계정도 남지 않는다`() {
        for (failure in listOf(InjectedRuntimeFailure(), InjectedCheckedFailure())) {
            var accountSeenInside = false
            val thrown = assertThrows(failure.javaClass) {
                repository.withHook({
                    accountSeenInside = repository.findAccount(Network.SIM, Asset.ETH, AccountKind.ASSET_WALLET, "HOUSE") != null
                    throw failure
                }) { service.open(wallet) }
            }

            assertEquals(failure, thrown)
            assertTrue(accountSeenInside, "실패 직전에는 계정이 기록되어 있어야 한다")
            assertEquals(0, fixture.state().accounts.size)
        }
    }
}

package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.OCCURRED_AT
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.async
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.await
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.eth
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.money
import io.github.byuntil.epoch.ledger.replay.LedgerReplayer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.math.BigInteger

class LedgerPostingTest : PostingScenario() {
    @Autowired
    private lateinit var replayer: LedgerReplayer

    private fun available(wei: BigInteger = BigInteger.ZERO, owner: Long = member) =
        fixture.account(AccountKind.LIABILITY_AVAILABLE, owner, wei = wei)

    private fun held(wei: BigInteger = BigInteger.ZERO, owner: Long = member, inPool: Long = pool) =
        fixture.account(AccountKind.LIABILITY_HELD, owner, inPool, wei)

    @Test
    fun `A9 부채끼리 옮기면 차변은 줄고 대변은 늘며 버전이 1씩 오른다`() {
        val available = available(eth(15))
        val held = held(eth(1))

        val posted = accepted(post(JournalKind.HOLD, available, held, eth(12)))

        assertBalance(available, eth(3), 1)
        assertBalance(held, eth(13), 1)
        val journal = repository.findJournal(posted.journalId)
        assertEquals(
            Journal(
                posted.journalId, Network.SIM, "key:1", posted.groupId, JournalKind.HOLD, available, held,
                money(eth(12)), OCCURRED_AT, null, "test",
            ),
            journal,
        )
        assertEquals(1, fixture.state().journals.size)
    }

    @Test
    fun `A9 자산과 부채는 함께 늘고 자산끼리는 한쪽에서 다른 쪽으로 옮겨진다`() {
        val wallet = fixture.account(AccountKind.ASSET_WALLET)
        val available = available()
        val inTransit = fixture.account(AccountKind.ASSET_IN_TRANSIT, pool = pool)

        val grant = accepted(post(JournalKind.GRANT, wallet, available, eth(10), "grant"))
        assertBalance(wallet, eth(10), 1)
        assertBalance(available, eth(10), 1)

        val send = accepted(post(JournalKind.SEND, inTransit, wallet, eth(4), "send"))
        assertBalance(inTransit, eth(4), 1)
        assertBalance(wallet, eth(6), 2)
        assertNotEquals(grant.groupId, send.groupId)
    }

    @Test
    fun `A9 작은 계정 ID의 잔액부터 잠근다`() {
        val available = available(eth(10))
        val held = held(eth(10))
        assertTrue(available.value < held.value)

        val cases = listOf(
            "차변 ID가 작을 때" to { post(JournalKind.HOLD, available, held, eth(1), "hold") },
            "대변 ID가 작을 때" to { post(JournalKind.UNHOLD, held, available, eth(1), "unhold") },
        )
        for ((description, action) in cases) {
            val posting = fixture.holdingBalanceLock(available) { tryLock ->
                val posting = async(action)
                fixture.awaitBlocked(listOf(posting))
                assertTrue(tryLock(held), "$description: 큰 ID를 먼저 잠갔다")
                posting
            }
            accepted(posting.await())
        }
    }

    @Test
    fun `A9 두 계정에 반대 방향 전기가 겹쳐도 교착 없이 끝난다`() {
        val available = available(eth(100))
        val held = held(eth(100))
        val rounds = 50

        val holds = async { repeat(rounds) { accepted(post(JournalKind.HOLD, available, held, eth(1), "hold:$it")) } }
        val unholds = async { repeat(rounds) { accepted(post(JournalKind.UNHOLD, held, available, eth(1), "unhold:$it")) } }
        holds.await()
        unholds.await()

        assertBalance(available, eth(100), 100)
        assertBalance(held, eth(100), 100)
        assertEquals(100, fixture.state().journals.size)
    }

    @Test
    fun `A10 보유 잔액과 같은 금액은 0원이 되고 1 wei라도 많으면 거절된다`() {
        val available = available(eth(10))
        val held = held()

        assertRejected(Rejection.INSUFFICIENT_BALANCE) {
            post(JournalKind.HOLD, available, held, eth(10) + BigInteger.ONE)
        }
        accepted(post(JournalKind.HOLD, available, held, eth(10)))

        assertBalance(available, BigInteger.ZERO, 1)
        assertBalance(held, eth(10), 1)
    }

    @Test
    fun `A10 대변으로 줄어드는 자산 계정도 잔액이 부족하면 거절한다`() {
        val wallet = fixture.account(AccountKind.ASSET_WALLET, wei = eth(1))
        val inTransit = fixture.account(AccountKind.ASSET_IN_TRANSIT, pool = pool, wei = eth(5))

        assertRejected(Rejection.INSUFFICIENT_BALANCE) { post(JournalKind.SEND, inTransit, wallet, eth(2)) }
    }

    @Test
    fun `A10 결과 잔액이 상한을 넘으면 아무것도 바뀌지 않는다`() {
        val max = BigInteger.TEN.pow(38) - BigInteger.ONE
        val wallet = fixture.account(AccountKind.ASSET_WALLET, wei = eth(1))
        val available = available(max)
        val before = fixture.state()

        val outcome = runCatching { post(JournalKind.GRANT, wallet, available, BigInteger.ONE) }

        val exception = outcome.exceptionOrNull()
        assertTrue(exception is IllegalArgumentException || outcome.getOrNull() is Outcome.Rejected, "$outcome")
        assertEquals(before, fixture.state())
    }

    @Test
    fun `A11 잔액이 충분해도 차변과 대변이 뒤집힌 HOLD를 거절한다`() {
        val available = available(eth(10))
        val held = held(eth(10))

        assertRejected(Rejection.RULE_VIOLATION) { post(JournalKind.HOLD, held, available, eth(1)) }
    }

    @Test
    fun `A11 다른 고객이나 다른 풀의 계정으로는 전기할 수 없다`() {
        val otherMember = fixture.db.member()
        val otherPool = fixture.db.pool()
        val available = available(eth(10))
        val validator = fixture.account(AccountKind.ASSET_VALIDATOR, pool = pool, wei = eth(10))
        val othersHeld = held(owner = otherMember)
        val othersUndistributed = fixture.account(AccountKind.LIABILITY_UNDISTRIBUTED, pool = otherPool)

        assertRejected(Rejection.RULE_VIOLATION) { post(JournalKind.HOLD, available, othersHeld, eth(1)) }
        assertRejected(Rejection.RULE_VIOLATION) { post(JournalKind.REWARD, validator, othersUndistributed, eth(1)) }
    }

    @Test
    fun `A11 반대 분개 종류는 일반 전기로 넣을 수 없다`() {
        val undistributed = fixture.account(AccountKind.LIABILITY_UNDISTRIBUTED, pool = pool, wei = eth(10))
        val claim = fixture.account(AccountKind.LIABILITY_REWARD_CLAIM, member, pool, eth(10))

        for (kind in listOf(JournalKind.REV_EARN, JournalKind.REVERSAL)) {
            assertRejected(Rejection.RULE_VIOLATION, description = "$kind") { post(kind, claim, undistributed, eth(1)) }
        }
    }

    @Test
    fun `A11 없는 계정, 같은 계정, 다른 네트워크나 자산의 계정을 거절한다`() {
        val wallet = fixture.account(AccountKind.ASSET_WALLET, wei = eth(10))
        val capital = fixture.account(AccountKind.EQUITY_CAPITAL, wei = eth(10))
        val hoodiCapital = fixture.account(AccountKind.EQUITY_CAPITAL, network = "HOODI")
        val krwWallet = fixture.account(AccountKind.ASSET_WALLET, asset = "KRW")
        val krwCapital = fixture.account(AccountKind.EQUITY_CAPITAL, asset = "KRW")
        val missing = AccountId(999_999)

        fun check(description: String, vararg reasons: Rejection, action: () -> Outcome) =
            assertRejected(*reasons, description = description, action = action)

        check("없는 차변", Rejection.INVALID_ACCOUNTS) { post(JournalKind.CAPITAL, missing, capital, eth(1)) }
        check("없는 대변", Rejection.INVALID_ACCOUNTS) { post(JournalKind.CAPITAL, wallet, missing, eth(1)) }
        check("같은 계정", Rejection.INVALID_ACCOUNTS, Rejection.RULE_VIOLATION) {
            post(JournalKind.CAPITAL, wallet, wallet, eth(1))
        }
        check("교차 네트워크", Rejection.INVALID_ACCOUNTS) { post(JournalKind.CAPITAL, wallet, hoodiCapital, eth(1)) }
        check("요청 네트워크만 다름", Rejection.INVALID_ACCOUNTS) {
            post(JournalKind.CAPITAL, wallet, capital, eth(1), network = Network.HOODI)
        }
        check("교차 자산", Rejection.INVALID_ACCOUNTS) { post(JournalKind.CAPITAL, wallet, krwCapital, eth(1)) }
        check("요청 자산만 다름", Rejection.INVALID_ACCOUNTS) {
            post(JournalKind.CAPITAL, wallet, capital, eth(1), asset = Asset.KRW)
        }
        check("KRW 업무", Rejection.INVALID_ACCOUNTS, Rejection.RULE_VIOLATION) {
            post(JournalKind.CAPITAL, krwWallet, krwCapital, eth(1), asset = Asset.KRW)
        }
    }

    @Test
    fun `A12 전액을 동결한 뒤 같은 요청을 다시 보내면 기존 전표를 돌려준다`() {
        val available = available(eth(10))
        val held = held()
        val first = accepted(post(JournalKind.HOLD, available, held, eth(10)))
        val before = fixture.state()

        assertEquals(first, accepted(post(JournalKind.HOLD, available, held, eth(10))))
        assertEquals(before, fixture.state())
        assertRejected(Rejection.KEY_CONFLICT) { post(JournalKind.HOLD, available, held, eth(9)) }
    }

    @Test
    fun `A12 새 전기와 재시도는 서로 다른 결과로 구분된다`() {
        val command = PostCommand(
            Network.SIM, "key:1", JournalKind.HOLD, available(eth(10)), held(), money(eth(1)), OCCURRED_AT, "test",
        )

        assertTrue(service.post(command).isNew())
        assertTrue(service.post(command).isRetry())
    }

    @Test
    fun `A12 발생 시각과 출처가 달라도 같은 요청이며 처음 값을 유지한다`() {
        val available = available(eth(10))
        val held = held()
        val first = accepted(post(JournalKind.HOLD, available, held, eth(1)))
        val before = fixture.state()

        val retried = service.post(
            PostCommand(
                Network.SIM, "key:1", JournalKind.HOLD, available, held, money(eth(1)),
                OCCURRED_AT.plusSeconds(60), "other-source",
            ),
        ).toOutcome()

        assertEquals(first, retried)
        assertEquals(before, fixture.state())
    }

    @Test
    fun `A12 같은 키에 핵심 내용이 하나라도 다르면 충돌이다`() {
        val otherMember = fixture.db.member()
        val undistributed = fixture.account(AccountKind.LIABILITY_UNDISTRIBUTED, pool = pool, wei = eth(10))
        val claim = fixture.account(AccountKind.LIABILITY_REWARD_CLAIM, member, pool, eth(10))
        val othersClaim = fixture.account(AccountKind.LIABILITY_REWARD_CLAIM, otherMember, pool, eth(10))
        val otherPoolClaim = fixture.account(AccountKind.LIABILITY_REWARD_CLAIM, member, fixture.db.pool(), eth(10))
        val available = available()
        accepted(post(JournalKind.EARN, undistributed, claim, eth(1), "earn"))
        accepted(post(JournalKind.RELEASE, claim, available, eth(1), "release"))

        assertRejected(Rejection.KEY_CONFLICT, description = "종류") {
            post(JournalKind.ADJ_EARN, undistributed, claim, eth(1), "earn")
        }
        assertRejected(Rejection.KEY_CONFLICT, description = "대변") {
            post(JournalKind.EARN, undistributed, othersClaim, eth(1), "earn")
        }
        assertRejected(Rejection.KEY_CONFLICT, description = "차변") {
            post(JournalKind.RELEASE, otherPoolClaim, available, eth(1), "release")
        }
        assertRejected(Rejection.KEY_CONFLICT, description = "금액") {
            post(JournalKind.EARN, undistributed, claim, eth(1) + BigInteger.ONE, "earn")
        }
        assertRejected(Rejection.KEY_CONFLICT, description = "자산") {
            post(JournalKind.EARN, undistributed, claim, eth(1), "earn", asset = Asset.KRW)
        }
        assertRejected(Rejection.KEY_CONFLICT, description = "없는 계정") {
            post(JournalKind.EARN, undistributed, AccountId(999_999), eth(1), "earn")
        }
    }

    @Test
    fun `A12 다른 네트워크에서는 같은 키를 따로 쓴다`() {
        val simWallet = fixture.account(AccountKind.ASSET_WALLET)
        val simCapital = fixture.account(AccountKind.EQUITY_CAPITAL)
        val hoodiWallet = fixture.account(AccountKind.ASSET_WALLET, network = "HOODI")
        val hoodiCapital = fixture.account(AccountKind.EQUITY_CAPITAL, network = "HOODI")

        val sim = accepted(post(JournalKind.CAPITAL, simWallet, simCapital, eth(1)))
        val hoodi = accepted(post(JournalKind.CAPITAL, hoodiWallet, hoodiCapital, eth(1), network = Network.HOODI))

        assertNotEquals(sim.journalId, hoodi.journalId)
    }

    @Test
    fun `A12 같은 요청 두 개가 잔액 잠금을 함께 기다려도 한 번만 반영된다`() {
        val available = available(eth(10))
        val held = held()

        val requests = fixture.holdingBalanceLock(available) {
            List(2) { async { post(JournalKind.HOLD, available, held, eth(10)) } }.also { fixture.awaitBlocked(it) }
        }
        val (first, second) = requests.map { accepted(it.await()) }

        assertEquals(first, second)
        assertEquals(1, fixture.state().journals.size)
        assertBalance(available, BigInteger.ZERO, 1)
        assertBalance(held, eth(10), 1)
    }

    @Test
    fun `A12 다른 계정을 쓰는 요청이 같은 키로 겹치면 나중 요청은 충돌로 거절된다`() {
        val otherMember = fixture.db.member()
        val available = available(eth(10))
        val held = held()
        val othersAvailable = available(eth(10), otherMember)
        val othersHeld = held(owner = otherMember)

        val pause = Pause()
        val first = async {
            repository.withHook({ if (it == HookPoint.AFTER_JOURNAL) pause.stopHere() }) {
                post(JournalKind.HOLD, available, held, eth(1))
            }
        }
        pause.awaitReached(first)
        val second = async { post(JournalKind.HOLD, othersAvailable, othersHeld, eth(1)) }
        fixture.awaitBlocked(listOf(second))
        pause.release()

        accepted(first.await())
        assertEquals(Outcome.Rejected(Rejection.KEY_CONFLICT), second.await())
        assertEquals(1, fixture.state().journals.size)
        assertBalance(othersAvailable, eth(10), 0)
        assertBalance(othersHeld, BigInteger.ZERO, 0)
    }

    @Test
    fun `A15 실제 전기와 반대 분개를 재생하면 저장된 잔액과 같다`() {
        val wallet = fixture.account(AccountKind.ASSET_WALLET)
        val capital = fixture.account(AccountKind.EQUITY_CAPITAL)
        val available = available()
        val held = held()

        accepted(post(JournalKind.CAPITAL, wallet, capital, eth(1), "capital"))
        accepted(post(JournalKind.GRANT, wallet, available, eth(32), "grant"))
        val hold = accepted(post(JournalKind.HOLD, available, held, eth(12), "hold"))
        accepted(reverse(hold.journalId))

        val report = replayer.replay()
        assertTrue(report.consistent, "$report")
        assertBalance(available, eth(32), 3)
    }
}

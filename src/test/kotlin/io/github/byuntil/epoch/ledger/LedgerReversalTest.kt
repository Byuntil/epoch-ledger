package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.async
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.await
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.eth
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigInteger

class LedgerReversalTest : PostingScenario() {
    private fun account(kind: AccountKind, wei: BigInteger = BigInteger.ZERO) = fixture.account(
        kind,
        member = member.takeIf { kind.ownedByMember },
        pool = pool.takeIf { kind.ownedByPool },
        wei = wei,
    )

    @ParameterizedTest
    @MethodSource("rules")
    fun `A13 일반 전표를 취소하면 계정이 뒤바뀐 전표가 추가되고 잔액이 돌아온다`(rule: PostingRuleTable.Rule) {
        val debit = account(rule.debit, eth(10))
        val credit = account(rule.credit, eth(10))
        val original = accepted(post(rule.kind, debit, credit, eth(3)))

        val reversal = accepted(reverse(original.journalId))

        val stored = checkNotNull(repository.findJournal(reversal.journalId))
        assertEquals(if (rule.kind == JournalKind.EARN) JournalKind.REV_EARN else JournalKind.REVERSAL, stored.kind)
        assertEquals(listOf(credit, debit), listOf(stored.debitId, stored.creditId))
        assertEquals(LedgerFixture.money(eth(3)), stored.amount)
        assertEquals(original.journalId, stored.reversalOf)
        assertEquals("rev:1", stored.businessKey)
        assertNotEquals(original.groupId, reversal.groupId)
        assertBalance(debit, eth(10), 2)
        assertBalance(credit, eth(10), 2)
        assertEquals(2, fixture.state().journals.size)
    }

    @Test
    fun `A14 고객 잔액이 0이 된 뒤에도 같은 취소 요청은 기존 반대 전표를 돌려준다`() {
        val wallet = account(AccountKind.ASSET_WALLET)
        val available = account(AccountKind.LIABILITY_AVAILABLE)
        val grant = accepted(post(JournalKind.GRANT, wallet, available, eth(10)))
        val first = accepted(reverse(grant.journalId))
        assertBalance(available, BigInteger.ZERO, 2)
        val before = fixture.state()

        assertEquals(first, accepted(reverse(grant.journalId)))
        assertEquals(before, fixture.state())
        assertRejected(Rejection.INVALID_REVERSAL) { reverse(grant.journalId, "rev:other") }
    }

    @Test
    fun `A14 없는 원전표, 다른 네트워크, 반대 분개 자체의 취소를 거절한다`() {
        val wallet = account(AccountKind.ASSET_WALLET, eth(10))
        val capital = account(AccountKind.EQUITY_CAPITAL, eth(10))
        val original = accepted(post(JournalKind.CAPITAL, wallet, capital, eth(1)))

        assertRejected(Rejection.INVALID_REVERSAL, description = "없는 원전표") { reverse(JournalId(999_999)) }
        assertRejected(Rejection.INVALID_REVERSAL, description = "다른 네트워크") {
            reverse(original.journalId, network = Network.HOODI)
        }
        val reversal = accepted(reverse(original.journalId))
        assertRejected(Rejection.INVALID_REVERSAL, description = "반대 분개의 취소") { reverse(reversal.journalId, "rev:2") }
    }

    @Test
    fun `A14 이미 써 버린 돈은 취소할 수 없다`() {
        val wallet = account(AccountKind.ASSET_WALLET)
        val available = account(AccountKind.LIABILITY_AVAILABLE)
        val held = account(AccountKind.LIABILITY_HELD)
        val grant = accepted(post(JournalKind.GRANT, wallet, available, eth(10), "grant"))
        accepted(post(JournalKind.HOLD, available, held, BigInteger.ONE, "hold"))

        assertRejected(Rejection.INSUFFICIENT_BALANCE) { reverse(grant.journalId) }
    }

    @Test
    fun `A14 일반 전표와 반대 전표는 서로의 업무 키를 쓸 수 없다`() {
        val wallet = account(AccountKind.ASSET_WALLET, eth(10))
        val capital = account(AccountKind.EQUITY_CAPITAL, eth(10))
        val first = accepted(post(JournalKind.CAPITAL, wallet, capital, eth(1), "capital:1"))
        val second = accepted(post(JournalKind.CAPITAL, wallet, capital, eth(1), "capital:2"))
        accepted(reverse(first.journalId, "rev:1"))

        assertRejected(Rejection.KEY_CONFLICT, description = "같은 키, 다른 원전표") { reverse(second.journalId, "rev:1") }
        assertRejected(Rejection.KEY_CONFLICT, description = "일반 전표의 키") { reverse(second.journalId, "capital:1") }
        assertRejected(Rejection.KEY_CONFLICT, description = "없는 원전표보다 사용 중인 키가 우선") {
            reverse(JournalId(999_999), "rev:1")
        }
        assertRejected(Rejection.KEY_CONFLICT, description = "반대 전표의 키") {
            post(JournalKind.CAPITAL, wallet, capital, eth(1), "rev:1")
        }
        // 원전표 참조만 빼고 기존 반대 전표와 같은 요청이다.
        assertRejected(Rejection.KEY_CONFLICT, description = "반대 전표를 흉내 낸 일반 전기") {
            post(JournalKind.REVERSAL, capital, wallet, eth(1), "rev:1")
        }
    }

    @Test
    fun `A14 새 반대 분개와 재시도는 서로 다른 결과로 구분된다`() {
        val original = accepted(
            post(JournalKind.CAPITAL, account(AccountKind.ASSET_WALLET), account(AccountKind.EQUITY_CAPITAL), eth(1)),
        )
        val command = ReverseCommand(Network.SIM, "rev:1", original.journalId, LedgerFixture.OCCURRED_AT, "test")

        assertTrue(service.reverse(command).isNew())
        assertTrue(service.reverse(command).isRetry())
    }

    @ParameterizedTest
    @ValueSource(strings = ["금액", "종류", "계정 방향"])
    fun `A14 같은 키의 반대 전표라도 원전표를 뒤집은 내용과 다르면 충돌이다`(difference: String) {
        val wallet = account(AccountKind.ASSET_WALLET, eth(10))
        val capital = account(AccountKind.EQUITY_CAPITAL, eth(10))
        val original = accepted(post(JournalKind.CAPITAL, wallet, capital, eth(5)))
        val sameDirection = difference == "계정 방향"
        fixture.db.journal(
            debitId = (if (sameDirection) wallet else capital).value,
            creditId = (if (sameDirection) capital else wallet).value,
            amount = (if (difference == "금액") BigInteger("9") else eth(5)).toString(),
            businessKey = "rev:1",
            kind = if (difference == "종류") "REV_EARN" else "REVERSAL",
            reversalOf = original.journalId.value,
        )

        assertRejected(Rejection.KEY_CONFLICT, description = difference) { reverse(original.journalId) }
    }

    @Test
    fun `A14 같은 키로 동시에 취소하면 한 번만 반영하고 같은 반대 전표를 돌려준다`() {
        val wallet = account(AccountKind.ASSET_WALLET)
        val available = account(AccountKind.LIABILITY_AVAILABLE)
        val original = accepted(post(JournalKind.GRANT, wallet, available, eth(10)))

        val requests = fixture.holdingBalanceLock(wallet) {
            List(2) { async { reverse(original.journalId) } }.also { fixture.awaitBlocked(it) }
        }
        val (first, second) = requests.map { accepted(it.await()) }

        assertEquals(first, second)
        assertEquals(2, fixture.state().journals.size)
        assertBalance(wallet, BigInteger.ZERO, 2)
        assertBalance(available, BigInteger.ZERO, 2)
    }

    @Test
    fun `A14 같은 원전표를 다른 키로 동시에 취소하면 하나만 성공한다`() {
        val wallet = account(AccountKind.ASSET_WALLET, eth(10))
        val capital = account(AccountKind.EQUITY_CAPITAL, eth(10))
        val original = accepted(post(JournalKind.CAPITAL, wallet, capital, eth(1)))

        val requests = fixture.holdingBalanceLock(wallet) {
            listOf("rev:a", "rev:b").map { key -> async { reverse(original.journalId, key) } }
                .also { fixture.awaitBlocked(it) }
        }
        val outcomes = requests.map { it.await() }

        assertEquals(1, outcomes.count { it is Outcome.Accepted }, "$outcomes")
        assertEquals(1, outcomes.count { it == Outcome.Rejected(Rejection.INVALID_REVERSAL) }, "$outcomes")
        assertBalance(wallet, eth(10), 2)
        assertBalance(capital, eth(10), 2)
        assertEquals(2, fixture.state().journals.size)
    }

    companion object {
        @JvmStatic
        fun rules() = PostingRuleTable.RULES
    }
}

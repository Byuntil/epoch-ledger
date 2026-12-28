package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.MemberId
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.common.PoolId
import io.github.byuntil.epoch.ledger.PostingRuleTable.Relation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PostingRulesTest {
    @Test
    fun `A11 분개표의 조합만 허용한다`() {
        val allowed = buildSet {
            for (kind in JournalKind.entries) {
                for (debit in AccountKind.entries) {
                    for (credit in AccountKind.entries) {
                        if (PostingRules.allowsAccounts(kind, debit, credit)) add(Triple(kind, debit, credit))
                    }
                }
            }
        }
        val expected = PostingRuleTable.RULES.map { Triple(it.kind, it.debit, it.credit) }.toSet()

        assertEquals(emptySet<Any>(), expected - allowed, "분개표에 있는데 거절한 조합")
        assertEquals(emptySet<Any>(), allowed - expected, "분개표에 없는데 허용한 조합")
    }

    @Test
    fun `A11 같은 고객이나 같은 풀이어야 하는 거래만 소유자를 비교한다`() {
        for (rule in PostingRuleTable.RULES) {
            val debit = account(1, rule.debit, member = 1, pool = 1)
            for (member in listOf(1L, 2L)) {
                for (pool in listOf(1L, 2L)) {
                    val expected = when (rule.relation) {
                        Relation.SAME_MEMBER -> member == 1L
                        Relation.SAME_POOL -> pool == 1L
                        Relation.NONE -> true
                    }
                    val credit = account(2, rule.credit, member, pool)
                    assertEquals(expected, PostingRules.allowsOwners(rule.kind, debit, credit), "$rule 고객 $member 풀 $pool")
                }
            }
        }
    }

    private fun account(id: Long, kind: AccountKind, member: Long, pool: Long) = Account(
        AccountId(id), Network.SIM, Asset.ETH, kind,
        memberId = MemberId(member).takeIf { kind.ownedByMember },
        poolId = PoolId(pool).takeIf { kind.ownedByPool },
    )
}

/** 스펙 D3의 분개표. */
object PostingRuleTable {
    enum class Relation { NONE, SAME_MEMBER, SAME_POOL }

    data class Rule(val kind: JournalKind, val debit: AccountKind, val credit: AccountKind, val relation: Relation)

    val RULES = listOf(
        Rule(JournalKind.GRANT, AccountKind.ASSET_WALLET, AccountKind.LIABILITY_AVAILABLE, Relation.NONE),
        Rule(JournalKind.CAPITAL, AccountKind.ASSET_WALLET, AccountKind.EQUITY_CAPITAL, Relation.NONE),
        Rule(JournalKind.HOLD, AccountKind.LIABILITY_AVAILABLE, AccountKind.LIABILITY_HELD, Relation.SAME_MEMBER),
        Rule(JournalKind.UNHOLD, AccountKind.LIABILITY_HELD, AccountKind.LIABILITY_AVAILABLE, Relation.SAME_MEMBER),
        Rule(JournalKind.RESERVE, AccountKind.LIABILITY_AVAILABLE, AccountKind.LIABILITY_RESERVED, Relation.SAME_MEMBER),
        Rule(JournalKind.UNRESERVE, AccountKind.LIABILITY_RESERVED, AccountKind.LIABILITY_AVAILABLE, Relation.SAME_MEMBER),
        Rule(JournalKind.SEND, AccountKind.ASSET_IN_TRANSIT, AccountKind.ASSET_WALLET, Relation.NONE),
        Rule(JournalKind.CREDIT, AccountKind.ASSET_VALIDATOR, AccountKind.ASSET_IN_TRANSIT, Relation.SAME_POOL),
        Rule(JournalKind.REWARD, AccountKind.ASSET_VALIDATOR, AccountKind.LIABILITY_UNDISTRIBUTED, Relation.SAME_POOL),
        Rule(JournalKind.LOSS, AccountKind.EXPENSE_LOSS, AccountKind.ASSET_VALIDATOR, Relation.NONE),
        Rule(JournalKind.QUARANTINE, AccountKind.ASSET_VALIDATOR, AccountKind.LIABILITY_QUARANTINE_POOL, Relation.SAME_POOL),
        Rule(JournalKind.QUARANTINE, AccountKind.ASSET_WALLET, AccountKind.LIABILITY_QUARANTINE_POOL, Relation.NONE),
        Rule(JournalKind.RECLASSIFY, AccountKind.LIABILITY_QUARANTINE_POOL, AccountKind.LIABILITY_QUARANTINE_HOUSE, Relation.NONE),
        Rule(JournalKind.RECLASSIFY, AccountKind.LIABILITY_QUARANTINE_POOL, AccountKind.LIABILITY_UNDISTRIBUTED, Relation.SAME_POOL),
        Rule(JournalKind.FEE, AccountKind.LIABILITY_UNDISTRIBUTED, AccountKind.REVENUE_FEE, Relation.NONE),
        Rule(JournalKind.EARN, AccountKind.LIABILITY_UNDISTRIBUTED, AccountKind.LIABILITY_REWARD_CLAIM, Relation.SAME_POOL),
        Rule(JournalKind.ADJ_EARN, AccountKind.LIABILITY_UNDISTRIBUTED, AccountKind.LIABILITY_REWARD_CLAIM, Relation.SAME_POOL),
        Rule(JournalKind.WITHDRAW, AccountKind.ASSET_WALLET, AccountKind.ASSET_VALIDATOR, Relation.NONE),
        Rule(JournalKind.RELEASE, AccountKind.LIABILITY_REWARD_CLAIM, AccountKind.LIABILITY_AVAILABLE, Relation.SAME_MEMBER),
        Rule(JournalKind.ADJ_RELEASE, AccountKind.LIABILITY_AVAILABLE, AccountKind.LIABILITY_REWARD_CLAIM, Relation.SAME_MEMBER),
        Rule(JournalKind.ADJ_RELEASE, AccountKind.LIABILITY_REWARD_CLAIM, AccountKind.LIABILITY_AVAILABLE, Relation.SAME_MEMBER),
    )
}

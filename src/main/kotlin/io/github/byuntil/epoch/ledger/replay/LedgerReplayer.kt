package io.github.byuntil.epoch.ledger.replay

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.math.BigInteger

/** 전표로 재구축한 잔액과 저장된 잔액이 다른 계정. [stored]가 null이면 잔액 행이 없다. */
data class BalanceMismatch(
    val accountId: Long,
    val network: String,
    val asset: String,
    val replayed: BigInteger,
    val stored: BigInteger?,
) {
    val difference: BigInteger get() = (stored ?: BigInteger.ZERO) - replayed
}

/** 저장된 잔액을 정상 방향별로 더한 값. 정상이면 두 합이 같다. */
data class Conservation(val network: String, val asset: String, val debit: BigInteger, val credit: BigInteger) {
    val balanced: Boolean get() = debit == credit
}

data class ReplayReport(
    val accountCount: Int,
    val mismatches: List<BalanceMismatch>,
    val conservation: List<Conservation>,
) {
    val consistent: Boolean get() = mismatches.isEmpty() && conservation.all { it.balanced }
}

@Service
class LedgerReplayer(private val reader: ReplayReader) {
    // 두 조회가 같은 스냅샷을 봐야 한다. REQUIRED이면 호출자의 READ COMMITTED 트랜잭션에 참여할 수 있어 항상 새로 연다.
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ, readOnly = true)
    fun replay(): ReplayReport {
        val totals = reader.journalTotals()
        val accounts = reader.accounts()

        // 저장된 잔액은 음수일 수 없으므로 재생 잔액이 음수인 계정도 불일치로 잡힌다.
        val mismatches = accounts.mapNotNull { account ->
            val replayed = replayedBalance(account, totals[account.id])
            if (replayed == account.balance) {
                null
            } else {
                BalanceMismatch(account.id, account.network, account.asset, replayed, account.balance)
            }
        }
        val conservation = accounts.groupBy { it.network to it.asset }.map { (key, group) ->
            Conservation(key.first, key.second, storedTotal(group, "DEBIT"), storedTotal(group, "CREDIT"))
        }
        return ReplayReport(accounts.size, mismatches, conservation)
    }

    private fun replayedBalance(account: StoredAccount, totals: JournalTotals?): BigInteger {
        if (totals == null) return BigInteger.ZERO
        return when (account.normalSide) {
            "DEBIT" -> totals.debit - totals.credit
            "CREDIT" -> totals.credit - totals.debit
            else -> error("알 수 없는 정상 방향: ${account.normalSide}")
        }
    }

    private fun storedTotal(accounts: List<StoredAccount>, side: String): BigInteger =
        accounts.filter { it.normalSide == side }.sumOf { it.balance ?: BigInteger.ZERO }
}

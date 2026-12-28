package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 잔액을 바꾸는 유일한 경로. */
@Service
class LedgerPostingService(private val repository: LedgerRepository) {
    @Transactional(rollbackFor = [Exception::class])
    fun post(command: PostCommand): PostingResult {
        existingResult(command, reversalOf = null)?.let { return it }
        return applyPosting(command, reversalOf = null)
    }

    @Transactional(rollbackFor = [Exception::class])
    fun reverse(command: ReverseCommand): PostingResult {
        repository.findJournal(command.network, command.businessKey)?.let { existing ->
            return if (existing.reversalOf == command.originalId) {
                PostingResult.AlreadyPosted(existing.id, existing.groupId)
            } else {
                PostingResult.KeyConflict
            }
        }

        val original = repository.findJournal(command.originalId) ?: return PostingResult.InvalidReversal
        if (original.network != command.network || original.reversalOf != null) {
            return PostingResult.InvalidReversal
        }
        return applyPosting(reversalCommand(command, original), reversalOf = original.id)
    }

    private fun existingResult(command: PostCommand, reversalOf: JournalId?): PostingResult? {
        val journal = repository.findJournal(command.network, command.businessKey) ?: return null
        val matches = journal.kind == command.kind &&
                journal.debitId == command.debitId && journal.creditId == command.creditId &&
                journal.amount == command.amount && journal.reversalOf == reversalOf
        return if (matches) PostingResult.AlreadyPosted(journal.id, journal.groupId) else PostingResult.KeyConflict
    }

    private fun applyPosting(command: PostCommand, reversalOf: JournalId?): PostingResult {
        val (debit, credit) = findValidAccounts(command) ?: return PostingResult.InvalidAccounts
        if (reversalOf == null && !allowsPosting(command.kind, debit, credit)) return PostingResult.RuleViolation

        val balances = repository.lockBalances(debit.id, credit.id)
        // 잠금을 기다리는 동안 같은 요청이나 다른 키의 반대 분개가 먼저 커밋됐을 수 있다.
        existingResult(command, reversalOf)?.let { return it }
        if (reversalOf != null && repository.findReversalOf(reversalOf) != null) {
            return PostingResult.InvalidReversal
        }

        val debitBalance = balances.getValue(debit.id)
        val creditBalance = balances.getValue(credit.id)
        val nextDebit = BalanceChange.calculate(debit.kind.normalSide, Side.DEBIT, debitBalance.amount, command.amount)
            ?: return PostingResult.InsufficientBalance
        val nextCredit =
            BalanceChange.calculate(credit.kind.normalSide, Side.CREDIT, creditBalance.amount, command.amount)
                ?: return PostingResult.InsufficientBalance

        val journal = repository.insertJournal(newJournal(command, reversalOf))
            ?: return checkNotNull(existingResult(command, reversalOf)) { "업무 키가 충돌한 전표를 찾을 수 없다" }

        repository.updateBalance(debitBalance, nextDebit)
        repository.updateBalance(creditBalance, nextCredit)
        return PostingResult.Posted(journal.id, journal.groupId)
    }

    private fun reversalCommand(command: ReverseCommand, original: Journal) = PostCommand(
        network = command.network,
        businessKey = command.businessKey,
        kind = if (original.kind == JournalKind.EARN) JournalKind.REV_EARN else JournalKind.REVERSAL,
        debitId = original.creditId,
        creditId = original.debitId,
        amount = original.amount,
        occurredAt = command.occurredAt,
        sourceRef = command.sourceRef,
    )

    private fun findValidAccounts(command: PostCommand): Pair<Account, Account>? {
        if (command.debitId == command.creditId || command.amount.asset != Asset.ETH) return null

        val debit = repository.findAccount(command.debitId) ?: return null
        val credit = repository.findAccount(command.creditId) ?: return null
        if (debit.network != command.network || credit.network != command.network) return null
        if (debit.asset != command.amount.asset || credit.asset != command.amount.asset) return null
        return debit to credit
    }

    private fun allowsPosting(kind: JournalKind, debit: Account, credit: Account): Boolean =
        PostingRules.allowsAccounts(kind, debit.kind, credit.kind) &&
                PostingRules.allowsOwners(kind, debit, credit)

    private fun newJournal(command: PostCommand, reversalOf: JournalId?) = NewJournal(
        network = command.network,
        businessKey = command.businessKey,
        groupId = repository.nextGroupId(),
        kind = command.kind,
        debitId = command.debitId,
        creditId = command.creditId,
        amount = command.amount,
        occurredAt = command.occurredAt,
        reversalOf = reversalOf,
        sourceRef = command.sourceRef,
    )
}

package io.github.byuntil.epoch.ledger

/** 일반 전표 18종의 분개 규칙. DB와 Spring을 쓰지 않는 순수 함수다. */
object PostingRules {
    fun allowsAccounts(kind: JournalKind, debit: AccountKind, credit: AccountKind): Boolean = when (kind) {
        JournalKind.GRANT ->
            debit == AccountKind.ASSET_WALLET && credit == AccountKind.LIABILITY_AVAILABLE
        JournalKind.CAPITAL ->
            debit == AccountKind.ASSET_WALLET && credit == AccountKind.EQUITY_CAPITAL
        JournalKind.HOLD ->
            debit == AccountKind.LIABILITY_AVAILABLE && credit == AccountKind.LIABILITY_HELD
        JournalKind.UNHOLD ->
            debit == AccountKind.LIABILITY_HELD && credit == AccountKind.LIABILITY_AVAILABLE
        JournalKind.RESERVE ->
            debit == AccountKind.LIABILITY_AVAILABLE && credit == AccountKind.LIABILITY_RESERVED
        JournalKind.UNRESERVE ->
            debit == AccountKind.LIABILITY_RESERVED && credit == AccountKind.LIABILITY_AVAILABLE
        JournalKind.SEND ->
            debit == AccountKind.ASSET_IN_TRANSIT && credit == AccountKind.ASSET_WALLET
        JournalKind.CREDIT ->
            debit == AccountKind.ASSET_VALIDATOR && credit == AccountKind.ASSET_IN_TRANSIT
        JournalKind.REWARD ->
            debit == AccountKind.ASSET_VALIDATOR && credit == AccountKind.LIABILITY_UNDISTRIBUTED
        JournalKind.LOSS ->
            debit == AccountKind.EXPENSE_LOSS && credit == AccountKind.ASSET_VALIDATOR
        JournalKind.QUARANTINE ->
            (debit == AccountKind.ASSET_VALIDATOR || debit == AccountKind.ASSET_WALLET) &&
                credit == AccountKind.LIABILITY_QUARANTINE_POOL
        JournalKind.RECLASSIFY ->
            debit == AccountKind.LIABILITY_QUARANTINE_POOL &&
                (credit == AccountKind.LIABILITY_QUARANTINE_HOUSE || credit == AccountKind.LIABILITY_UNDISTRIBUTED)
        JournalKind.FEE ->
            debit == AccountKind.LIABILITY_UNDISTRIBUTED && credit == AccountKind.REVENUE_FEE
        JournalKind.EARN, JournalKind.ADJ_EARN ->
            debit == AccountKind.LIABILITY_UNDISTRIBUTED && credit == AccountKind.LIABILITY_REWARD_CLAIM
        JournalKind.WITHDRAW ->
            debit == AccountKind.ASSET_WALLET && credit == AccountKind.ASSET_VALIDATOR
        JournalKind.RELEASE ->
            debit == AccountKind.LIABILITY_REWARD_CLAIM && credit == AccountKind.LIABILITY_AVAILABLE
        JournalKind.ADJ_RELEASE ->
            (debit == AccountKind.LIABILITY_AVAILABLE && credit == AccountKind.LIABILITY_REWARD_CLAIM) ||
                (debit == AccountKind.LIABILITY_REWARD_CLAIM && credit == AccountKind.LIABILITY_AVAILABLE)
        JournalKind.REV_EARN, JournalKind.REVERSAL -> false
    }

    /** 허용된 조합의 두 계정이 [kind]가 요구하는 같은 고객 또는 같은 풀 소유인가. */
    fun allowsOwners(kind: JournalKind, debit: Account, credit: Account): Boolean {
        val samePool = debit.poolId != null && debit.poolId == credit.poolId
        return when (kind) {
            JournalKind.HOLD, JournalKind.UNHOLD, JournalKind.RESERVE, JournalKind.UNRESERVE,
            JournalKind.RELEASE, JournalKind.ADJ_RELEASE ->
                debit.memberId != null && debit.memberId == credit.memberId
            JournalKind.CREDIT, JournalKind.REWARD, JournalKind.EARN, JournalKind.ADJ_EARN -> samePool
            JournalKind.QUARANTINE -> debit.kind == AccountKind.ASSET_WALLET || samePool
            JournalKind.RECLASSIFY -> credit.kind == AccountKind.LIABILITY_QUARANTINE_HOUSE || samePool
            JournalKind.GRANT, JournalKind.CAPITAL, JournalKind.SEND, JournalKind.LOSS,
            JournalKind.FEE, JournalKind.WITHDRAW -> true
            JournalKind.REV_EARN, JournalKind.REVERSAL -> false
        }
    }
}

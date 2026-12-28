package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.*
import java.time.Instant

data class Account(
    val id: AccountId,
    val network: Network,
    val asset: Asset,
    val kind: AccountKind,
    val memberId: MemberId?,
    val poolId: PoolId?,
)

data class Balance(val accountId: AccountId, val amount: Money, val version: Long)

data class NewJournal(
    val network: Network,
    val businessKey: String,
    val groupId: JournalGroupId,
    val kind: JournalKind,
    val debitId: AccountId,
    val creditId: AccountId,
    val amount: PositiveMoney,
    val occurredAt: Instant,
    val reversalOf: JournalId?,
    val sourceRef: String,
)

/** 자산은 [amount]에 들어 있다. */
data class Journal(
    val id: JournalId,
    val network: Network,
    val businessKey: String,
    val groupId: JournalGroupId,
    val kind: JournalKind,
    val debitId: AccountId,
    val creditId: AccountId,
    val amount: PositiveMoney,
    val occurredAt: Instant,
    val reversalOf: JournalId?,
    val sourceRef: String,
)

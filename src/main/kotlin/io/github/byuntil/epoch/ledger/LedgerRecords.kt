package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.MemberId
import io.github.byuntil.epoch.common.Money
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.common.PoolId
import io.github.byuntil.epoch.common.PositiveMoney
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

/** 아직 저장하지 않은 전표. */
data class NewJournal(
    val network: Network,
    val businessKey: String,
    val groupId: Long,
    val kind: JournalKind,
    val debitId: AccountId,
    val creditId: AccountId,
    val amount: PositiveMoney,
    val occurredAt: Instant,
    val reversalOf: JournalId?,
    val sourceRef: String,
)

/** 저장된 전표. 자산은 [amount]에 들어 있다. */
data class Journal(
    val id: JournalId,
    val network: Network,
    val businessKey: String,
    val groupId: Long,
    val kind: JournalKind,
    val debitId: AccountId,
    val creditId: AccountId,
    val amount: PositiveMoney,
    val occurredAt: Instant,
    val reversalOf: JournalId?,
    val sourceRef: String,
)

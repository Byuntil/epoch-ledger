package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.MemberId
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.common.PoolId
import io.github.byuntil.epoch.common.PositiveMoney
import java.time.Instant

/** 잘못된 자산과 소유자는 생성할 때 IllegalArgumentException으로 거절한다. */
data class OpenAccountCommand(
    val network: Network,
    val asset: Asset,
    val kind: AccountKind,
    val memberId: MemberId? = null,
    val poolId: PoolId? = null,
) {
    init {
        require(asset == Asset.ETH) { "ETH 계정만 개설할 수 있다: $asset" }
        require((memberId != null) == kind.ownedByMember) { "$kind 계정의 고객 소유자가 규칙과 다르다: $memberId" }
        require((poolId != null) == kind.ownedByPool) { "$kind 계정의 풀 소유자가 규칙과 다르다: $poolId" }
    }

    val ownerKey: String
        get() = listOfNotNull(poolId?.let { "POOL:${it.value}" }, memberId?.let { "USER:${it.value}" })
            .joinToString(":")
            .ifEmpty { "HOUSE" }
}

/** 단건 전기 요청. 자산은 [amount]에 들어 있다. */
data class PostCommand(
    val network: Network,
    val businessKey: String,
    val kind: JournalKind,
    val debitId: AccountId,
    val creditId: AccountId,
    val amount: PositiveMoney,
    val occurredAt: Instant,
    val sourceRef: String,
)

/** 계정, 금액, 종류는 원전표에서 정해지므로 요청으로 받지 않는다. */
data class ReverseCommand(
    val network: Network,
    val businessKey: String,
    val originalId: JournalId,
    val occurredAt: Instant,
    val sourceRef: String,
)

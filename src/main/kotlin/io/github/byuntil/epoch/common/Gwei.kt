package io.github.byuntil.epoch.common

import java.math.BigInteger

private val WEI_PER_GWEI: BigInteger = BigInteger.TEN.pow(9)

/** ETH의 보조 단위. 1 gwei는 10^9 wei다. */
@JvmInline
value class Gwei(val value: BigInteger) {
    init {
        // 10^38 상한은 wei 기준이므로 toMoney()에서 Money가 검사한다.
        require(value >= BigInteger.ZERO) { "gwei는 0 이상 : $value" }
    }

    fun toMoney(): Money = Money(Asset.ETH, value * WEI_PER_GWEI)
}

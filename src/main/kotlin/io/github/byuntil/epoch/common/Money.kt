package io.github.byuntil.epoch.common

import java.math.BigInteger

// DB의 money_wei 도메인과 같은 상한이다. 10^38 자체는 허용하지 않는다.
internal val MONEY_LIMIT: BigInteger = BigInteger.TEN.pow(38)

/** 0 이상 10^38 미만의 최소 단위 정수 금액. 잔액에 쓴다. */
data class Money(val asset: Asset, val amount: BigInteger) : Comparable<Money> {
    init {
        require(amount >= BigInteger.ZERO && amount < MONEY_LIMIT) {
            "Money의 amount는 0이상 10^38미만만 허용: $amount"
        }
    }

    // 연산 결과도 생성자를 거치므로 범위를 다시 검사한다.
    operator fun plus(other: Money): Money {
        requireSameAsset(other)
        return Money(asset, amount + other.amount)
    }

    operator fun minus(other: Money): Money {
        requireSameAsset(other)
        return Money(asset, amount - other.amount)
    }

    override fun compareTo(other: Money): Int {
        requireSameAsset(other)
        return amount.compareTo(other.amount)
    }

    // 0이면 PositiveMoney의 생성자가 거절한다.
    fun toPositive(): PositiveMoney = PositiveMoney(asset, amount)

    private fun requireSameAsset(other: Money) {
        require(asset == other.asset) { "자산이 다르다: $asset, ${other.asset}" }
    }

    companion object {
        // BigInteger는 "+1", "007", 전각 숫자도 받으므로 형식을 먼저 검사한다.
        // 자릿수 제한은 아주 긴 입력을 변환하기 전에 거른다.
        private val FORMAT = Regex("[1-9][0-9]{0,37}|0")
        fun parse(asset: Asset, text: String): Money {
            require(FORMAT.matches(text)) { "정해진 format이 아닙니다: ${text.length}" }
            return Money(asset, text.toBigInteger())
        }
    }
}

/** 1 이상 10^38 미만의 최소 단위 정수 금액. 전표에 쓴다. */
data class PositiveMoney(val asset: Asset, val amount: BigInteger) : Comparable<PositiveMoney> {
    init {
        require(amount >= BigInteger.ONE && amount < MONEY_LIMIT) {
            "PositiveMoney의 amount는 1이상 10^38미만만 허용: $amount"
        }
    }

    operator fun plus(other: PositiveMoney): PositiveMoney {
        requireSameAsset(other)
        return PositiveMoney(asset, amount + other.amount)
    }

    operator fun minus(other: PositiveMoney): PositiveMoney {
        requireSameAsset(other)
        return PositiveMoney(asset, amount - other.amount)
    }

    override fun compareTo(other: PositiveMoney): Int {
        requireSameAsset(other)
        return amount.compareTo(other.amount)
    }

    private fun requireSameAsset(other: PositiveMoney) {
        require(asset == other.asset) { "자산이 다르다: $asset, ${other.asset}" }
    }
}

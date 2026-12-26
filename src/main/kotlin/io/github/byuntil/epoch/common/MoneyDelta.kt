package io.github.byuntil.epoch.common

import java.math.BigInteger

/** 정정 차액. 절댓값이 10^38 미만인 0이 아닌 정수다. */
data class MoneyDelta(val asset: Asset, val amount: BigInteger) {
    init {
        require(BigInteger.ZERO != amount) { "차액은 0이 아니어야 한다 : $amount" }
        require(amount > -MONEY_LIMIT && amount < MONEY_LIMIT) {
            "차액은 절댓값이 10^38 미만이어야 한다 : $amount"
        }
    }

    companion object {
        private val FORMAT = Regex("-?[1-9][0-9]{0,37}")
        fun parse(asset: Asset, text: String): MoneyDelta {
            require(FORMAT.matches(text)) { "정해진 형식이 아닙니다 : ${text.length}" }
            return MoneyDelta(asset, text.toBigInteger())
        }
    }
}

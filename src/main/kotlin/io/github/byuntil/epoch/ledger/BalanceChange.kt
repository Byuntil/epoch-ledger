package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Money
import io.github.byuntil.epoch.common.PositiveMoney

object BalanceChange {
    /** 잔액이 부족할 때만 null을 반환한다. 자산 불일치와 상한 초과는 Money의 예외를 그대로 전달한다. */
    fun calculate(
        normalSide: Side,
        side: Side,
        current: Money,
        amount: PositiveMoney,
    ): Money? {
        val change = Money(amount.asset, amount.amount)
        if (normalSide == side) {
            return current + change
        }

        if (current < change) return null
        return current - change
    }
}

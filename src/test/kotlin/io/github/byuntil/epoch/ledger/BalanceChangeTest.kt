package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.Money
import io.github.byuntil.epoch.common.PositiveMoney
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class BalanceChangeTest {
    private fun balance(wei: Int) = Money(Asset.ETH, wei.toBigInteger())
    private fun amount(wei: Int) = PositiveMoney(Asset.ETH, wei.toBigInteger())

    @Test
    fun `차변 정상 계정은 차변에서 증가한다`() {
        assertEquals(balance(5), BalanceChange.calculate(Side.DEBIT, Side.DEBIT, balance(0), amount(5)))
    }

    @Test
    fun `차변 정상 계정에서 대변으로 전액을 차감하면 0이 된다`() {
        assertEquals(balance(0), BalanceChange.calculate(Side.DEBIT, Side.CREDIT, balance(5), amount(5)))
    }

    @Test
    fun `잔액보다 많이 차감하면 null을 반환한다`() {
        assertNull(BalanceChange.calculate(Side.DEBIT, Side.CREDIT, balance(5), amount(6)))
    }

    @Test
    fun `대변 정상 계정은 차변에서 감소한다`() {
        assertEquals(balance(3), BalanceChange.calculate(Side.CREDIT, Side.DEBIT, balance(15), amount(12)))
    }

    @Test
    fun `대변 정상 계정은 대변에서 증가한다`() {
        assertEquals(balance(1), BalanceChange.calculate(Side.CREDIT, Side.CREDIT, balance(0), amount(1)))
    }

    @Test
    fun `최대 잔액에 1 wei를 더하면 예외가 발생한다`() {
        val max = Money(Asset.ETH, "9".repeat(38).toBigInteger())
        assertThrows<IllegalArgumentException> {
            BalanceChange.calculate(Side.CREDIT, Side.CREDIT, max, amount(1))
        }
    }

    @Test
    fun `자산이 다르면 잔액 부족으로 처리하지 않는다`() {
        val won = PositiveMoney(Asset.KRW, 6.toBigInteger())
        assertThrows<IllegalArgumentException> {
            BalanceChange.calculate(Side.DEBIT, Side.CREDIT, balance(5), won)
        }
    }
}

package io.github.byuntil.epoch.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

// gwei와 wei를 섞는 실수는 타입이 달라 컴파일되지 않으므로 테스트하지 않는다.
class GweiTest {
    private fun gwei(value: String) = Gwei(value.toBigInteger())
    private fun eth(amount: String) = Money(Asset.ETH, amount.toBigInteger())

    @Test
    fun `gwei를 10의 9제곱배 한 wei로 바꾼다`() {
        assertEquals(eth("0"), gwei("0").toMoney())
        assertEquals(eth("103000000000"), gwei("103").toMoney())
        assertEquals(eth("32000000000000000000"), gwei("32000000000").toMoney())
    }

    @Test
    fun `상한은 변환한 뒤의 값에 적용한다`() {
        val largest = gwei("9".repeat(29))
        assertEquals(eth("9".repeat(29) + "0".repeat(9)), largest.toMoney())

        // 생성은 되고 변환이 거절되어야 하므로 assertThrows 밖에서 만든다.
        val tooLarge = gwei("1" + "0".repeat(29))
        assertThrows<IllegalArgumentException> { tooLarge.toMoney() }
    }

    @Test
    fun `음수 gwei는 거절한다`() {
        assertThrows<IllegalArgumentException> { gwei("-1") }
    }
}
